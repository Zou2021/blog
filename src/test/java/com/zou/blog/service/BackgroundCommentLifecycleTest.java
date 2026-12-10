package com.zou.blog.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import com.total.ai.OfficialAiProperties;
import com.zou.blog.config.*;
import com.zou.blog.mapper.custom.CommentsMapper;
import com.zou.blog.mapper.generator.ArticleMapper;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.dto.AiReplyResult;
import com.zou.blog.model.enums.CommentAuditStatus;
import com.zou.blog.service.impl.*;
import com.zou.blog.service.image.ArticleImageService;
import com.zou.blog.service.support.CommentCacheInvalidator;
import com.zou.blog.util.CommentAuditStatusCodec;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import java.net.InetSocketAddress;
import java.io.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.any;

/** Real HTTP, mapped SQL and transactional reply persistence; no external API, storage or email. */
@Timeout(15)
class BackgroundCommentLifecycleTest {
 @ParameterizedTest @CsvSource({"audit,true", "reply,true", "image,true", "image,false"})
 void pageWaitExpiresButTheSameJobFinishesAndCommitsExactlyOnce(String slowPhase, boolean official)throws Exception {
  try(Fixture f=new Fixture(slowPhase, official)) {
   Future<Boolean> job=f.worker.submit(()->f.service.processComment(7));
   assertTrue(f.started.await(5,TimeUnit.SECONDS));
   assertThrows(TimeoutException.class,()->job.get(50,TimeUnit.MILLISECONDS));
   Thread.sleep(1200); // Beyond both the configured background budget and the page wait.
   assertFalse(job.isDone(),"The browser wait must not cancel a background provider call");
   assertTrue(f.service.processComment(7),"Duplicate submissions attach to the existing job");
   assertEquals(1,f.slowCalls.get());assertEquals(0,f.jdbc.queryForObject("SELECT COUNT(*) FROM article_comments WHERE parent_id=7",Integer.class));
   f.release.countDown();assertTrue(job.get(7,TimeUnit.SECONDS));
   Comments saved=f.mapper.selectById(7);assertEquals(CommentAuditStatus.AI_REPLIED,CommentAuditStatusCodec.decode(saved.getIp(),saved.getIsVisible()));
   assertEquals(1,f.jdbc.queryForObject("SELECT COUNT(*) FROM article_comments WHERE parent_id=7",Integer.class));
   assertEquals(1,f.slowCalls.get());
   String answer=f.jdbc.queryForObject("SELECT content FROM article_comments WHERE parent_id=7",String.class);
   assertTrue(answer.contains(slowPhase.equals("image")?"https://images.example/late.png":"等待超时"),answer);
   verifyNoInteractions(f.mail);
  }
 }
 @Test void manualApprovalQueuesOneReplyWithoutAuditEvenWhenAutomaticRepliesAreDisabled()throws Exception {
  try(Fixture f=new Fixture("reply",false)) {
   f.jdbc.update("UPDATE article_comments SET is_visible=0,ip=? WHERE id=7",CommentAuditStatusCodec.encode("guest:127.0.0.1",CommentAuditStatus.REJECTED,"blocked"));
   ((AiCommentProperties)ReflectionTestUtils.getField(f.service,"aiCommentProperties")).setReplyEnabled(false);
   assertTrue(f.comments.updateAuditStatus(7,CommentAuditStatus.APPROVED,null));
   assertEquals(CommentAuditStatus.AI_REPLY_PENDING,CommentAuditStatusCodec.decode(f.mapper.selectById(7).getIp(),1));verify(f.tasks).asyncProcessComment(7);
   AiCommentServiceImpl service=spy(f.service);doThrow(new AssertionError("Manual approval must not re-audit")).when(service).auditComment(any());
   Future<Boolean> job=f.worker.submit(()->service.processComment(7));assertTrue(f.started.await(5,TimeUnit.SECONDS));
   assertTrue(f.comments.updateAuditStatus(7,CommentAuditStatus.APPROVED,null));verify(f.tasks,times(1)).asyncProcessComment(7);
   f.release.countDown();assertTrue(job.get(5,TimeUnit.SECONDS));assertEquals(1,f.jdbc.queryForObject("SELECT COUNT(*) FROM article_comments WHERE parent_id=7",Integer.class));
   assertTrue(f.comments.updateAuditStatus(7,CommentAuditStatus.REJECTED,null));assertTrue(f.comments.updateAuditStatus(7,CommentAuditStatus.APPROVED,null));verify(f.tasks,times(1)).asyncProcessComment(7);
  }
 }
 @Test void manualApprovalOfRepliesToAiQueuesButRepliesToOrdinaryReadersDoNot()throws Exception {
  for(boolean ai:new boolean[]{true,false})try(Fixture f=new Fixture("image",false)){
   Comments parent=new Comments();parent.setId(8);parent.setParentId(-1);parent.setBlogId(42);parent.setIsVisible(1);parent.setIp(ai?"ai:127.0.0.1":"guest:127.0.0.1");parent.setContent("parent");f.mapper.insert(parent);
   f.jdbc.update("UPDATE article_comments SET parent_id=8,is_visible=0,ip=? WHERE id=7",CommentAuditStatusCodec.encode("guest:127.0.0.1",CommentAuditStatus.REJECTED,"blocked"));
   assertTrue(f.comments.updateAuditStatus(7,CommentAuditStatus.APPROVED,null));assertEquals(ai?CommentAuditStatus.AI_REPLY_PENDING:CommentAuditStatus.APPROVED,CommentAuditStatusCodec.decode(f.mapper.selectById(7).getIp(),1));
   if(ai)verify(f.tasks).asyncProcessComment(7);else verifyNoInteractions(f.tasks);
  }
 }
 @ParameterizedTest @CsvSource({"owner:127.0.0.1","guest:127.0.0.1"})
 void everyNewTopLevelCommentRepliesEvenWhenTheGlobalReplySwitchIsOff(String origin)throws Exception {
  try(Fixture f=new Fixture("reply",false)){
   f.jdbc.update("UPDATE article_comments SET ip=? WHERE id=7",CommentAuditStatusCodec.encode(origin,CommentAuditStatus.PENDING,null));
   ((AiCommentProperties)ReflectionTestUtils.getField(f.service,"aiCommentProperties")).setReplyEnabled(false);
   Future<Boolean> job=f.worker.submit(()->f.service.processComment(7));assertTrue(f.started.await(5,TimeUnit.SECONDS));f.release.countDown();assertTrue(job.get(5,TimeUnit.SECONDS));
   assertEquals(1,f.jdbc.queryForObject("SELECT COUNT(*) FROM article_comments WHERE parent_id=7",Integer.class));
  }
 }
 @Test void backgroundConfigurationDoesNotLengthenForegroundClients()throws Exception {
  AiCommentProperties comments=new AiCommentProperties();PreferredAiProperties preferred=new PreferredAiProperties();OfficialAiProperties official=new OfficialAiProperties();
  try(CommentAiProviderForTest p=new CommentAiProviderForTest(new CommentAiProvider(comments,official,preferred,new ObjectMapper(),mock(ArticleImageService.class)))) {
   PreferredAiProperties actual=(PreferredAiProperties)ReflectionTestUtils.getField(p.value.client(),"properties");
   assertEquals(300000,actual.getTextTimeoutMs());assertEquals(600000,actual.getImageTimeoutMs());
   assertEquals(45000,preferred.getTextTimeoutMs());assertEquals(90000,preferred.getImageTimeoutMs());assertEquals(600000,official.getImageTimeoutMs());
  }
 }
 static final class CommentAiProviderForTest implements AutoCloseable {final CommentAiProvider value;CommentAiProviderForTest(CommentAiProvider value){this.value=value;}public void close(){value.close();}}
 static final class Fixture implements AutoCloseable {
  final ExecutorService worker=Executors.newSingleThreadExecutor();final ExecutorService httpWorkers=Executors.newCachedThreadPool();
  final CountDownLatch started=new CountDownLatch(1),release=new CountDownLatch(1);final AtomicInteger slowCalls=new AtomicInteger();
  com.total.ai.OfficialAiClient officialTest;
  final CommentService comments;final AiCommentTaskService tasks=mock(AiCommentTaskService.class);
  final HttpServer server;final JdbcTemplate jdbc;final CommentsMapper mapper;final AiCommentServiceImpl service;final CommentAiProvider provider;
  final com.zou.blog.email.EmailService mail=mock(com.zou.blog.email.EmailService.class);
  Fixture(String phase, boolean useOfficial)throws Exception {
   DriverManagerDataSource ds=new DriverManagerDataSource("jdbc:h2:mem:comment_"+UUID.randomUUID().toString().replace("-","")+";MODE=MySQL;DB_CLOSE_DELAY=-1","sa","");jdbc=new JdbcTemplate(ds);
   jdbc.execute("CREATE TABLE article_comments(id INT AUTO_INCREMENT PRIMARY KEY,nickname VARCHAR(100),email VARCHAR(255),content CLOB,create_time TIMESTAMP,blog_id INT,is_visible INT,avatar VARCHAR(500),blog_url VARCHAR(500),province VARCHAR(255),ip VARCHAR(2048),update_time TIMESTAMP,sort INT,parent_id INT,parent_name VARCHAR(100))");
   MybatisConfiguration config=new MybatisConfiguration();config.setMapUnderscoreToCamelCase(true);config.setLocalCacheScope(org.apache.ibatis.session.LocalCacheScope.STATEMENT);config.addMapper(CommentsMapper.class);
   MybatisSqlSessionFactoryBean factory=new MybatisSqlSessionFactoryBean();factory.setDataSource(ds);factory.setConfiguration(config);mapper=new SqlSessionTemplate(factory.getObject()).getMapper(CommentsMapper.class);
   Comments original=new Comments();original.setId(7);original.setBlogId(42);original.setParentId(-1);original.setNickname("reader");original.setEmail("reader@example.invalid");original.setContent(phase.equals("image")?"请生成一张猫咪照片":"等待超时是否会取消后台任务？");original.setIp(CommentAuditStatusCodec.encode("guest:127.0.0.1",CommentAuditStatus.PENDING,null));original.setIsVisible(CommentAuditStatusCodec.visibilityForStorage(CommentAuditStatus.PENDING));mapper.insert(original);
   CommentServiceImpl persistence=new CommentServiceImpl();org.springframework.test.util.ReflectionTestUtils.setField(persistence, "imageUsage", org.mockito.Mockito.mock(com.zou.blog.service.image.ImageUsageIndex.class));
        ReflectionTestUtils.setField(persistence,"commentsMapper",mapper);ReflectionTestUtils.setField(persistence,"baseMapper",mapper);ReflectionTestUtils.setField(persistence,"commentCacheInvalidator",mock(CommentCacheInvalidator.class));
   ProxyFactory proxy=new ProxyFactory(persistence);proxy.setInterfaces(CommentService.class);proxy.addAdvice(new TransactionInterceptor(new DataSourceTransactionManager(ds),new AnnotationTransactionAttributeSource()));this.comments=(CommentService)proxy.getProxy();ReflectionTestUtils.setField(persistence,"aiCommentTaskService",tasks);
   ByteArrayOutputStream png=new ByteArrayOutputStream();ImageIO.write(new BufferedImage(2,2,BufferedImage.TYPE_INT_RGB),"png",png);
   ObjectMapper json=new ObjectMapper();server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);server.setExecutor(httpWorkers);
   server.createContext("/v1/",e->{
    byte[] input=read(e.getRequestBody());boolean image=e.getRequestURI().getPath().endsWith("/images/generations");com.fasterxml.jackson.databind.JsonNode payload=json.readTree(input);boolean responseApi=payload.has("input");String system=image?"":responseApi?payload.at("/input/0/content/0/text").asText():payload.at("/messages/0/content").asText();String kind=image?"image":(system.contains("requested") && system.contains("action") && system.contains("needs_clarification"))?"policy":system.contains("emojis")?"reply":"audit";
    if(kind.equals(phase)){slowCalls.incrementAndGet();started.countDown();try{if(!release.await(8,TimeUnit.SECONDS))throw new IOException("Test release timed out");}catch(InterruptedException ex){Thread.currentThread().interrupt();throw new IOException(ex);}}
    String result;
    if(image)result="{\"data\":[{\"b64_json\":\""+Base64.getEncoder().encodeToString(png.toByteArray())+"\"}]}";
    else{String text=kind.equals("policy")?("{\"requested\":"+phase.equals("image")+",\"action\":\""+(phase.equals("image")?"generate":"none")+"\",\"category\":\"safe\",\"confidence\":0.99,\"prompt\":\"按用户描述绘制一只猫\"}"):kind.equals("reply")?"{\"reply\":\"等待超时只结束当前等待，需要显式取消并由任务响应中断。\",\"emojis\":[]}":"{\"approved\":true,\"confidence\":0.99,\"reason\":\"正常交流\"}";result="{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":"+json.writeValueAsString(text)+"}}]}";}
    if(responseApi&&!image){String value=json.readTree(result).at("/choices/0/message/content").asText();result="{\"status\":\"completed\",\"output\":[{\"type\":\"message\",\"content\":[{\"type\":\"output_text\",\"text\":"+json.writeValueAsString(value)+"}]}]}";}
    byte[] body=result.getBytes(java.nio.charset.StandardCharsets.UTF_8);e.getResponseHeaders().set("Content-Type","application/json");e.sendResponseHeaders(200,body.length);try(OutputStream out=e.getResponseBody()){out.write(body);}
   });server.start();
   AiCommentProperties settings=new AiCommentProperties();settings.setBackgroundTextTimeoutMs(1000);settings.setBackgroundImageTimeoutMs(1000);PreferredAiProperties pref=new PreferredAiProperties();pref.setApiKey("unit-key");pref.setBaseUrl("http://127.0.0.1:"+server.getAddress().getPort()+"/v1");pref.setTextTimeoutMs(80);pref.setImageTimeoutMs(80);
   ArticleImageService images=mock(ArticleImageService.class);when(images.upload(any(byte[].class))).thenReturn("https://images.example/late.png");provider=new CommentAiProvider(settings,new OfficialAiProperties(),pref,json,images);
   if(useOfficial){
    com.total.ai.OfficialAiClient originalOfficial=(com.total.ai.OfficialAiClient)ReflectionTestUtils.getField(provider,"official");
    OfficialAiProperties originalSettings=(OfficialAiProperties)ReflectionTestUtils.getField(originalOfficial,"p");originalSettings.setApiKey("unit-official-key");originalSettings.setBaseUrl(pref.getBaseUrl());
    java.lang.reflect.Constructor<com.total.ai.OfficialAiClient> constructor=com.total.ai.OfficialAiClient.class.getDeclaredConstructor(OfficialAiProperties.class,okhttp3.OkHttpClient.class,java.util.function.LongSupplier.class,boolean.class);constructor.setAccessible(true);
    officialTest=constructor.newInstance(originalSettings,new okhttp3.OkHttpClient(),(java.util.function.LongSupplier)()->System.nanoTime()/1000000,true);provider.client().useOfficialClient(officialTest);
   }
   service=new AiCommentServiceImpl(){@Override public AiReplyResult generateReply(Comments original){return super.generateReply(original,"后台任务", "等待超时只结束等待，取消任务需要任务配合。");}};
   EmojiService emojis=mock(EmojiService.class);when(emojis.getAvailableEmojiNames()).thenReturn(Collections.emptySet());
   ReflectionTestUtils.setField(service,"aiCommentProperties",settings);ReflectionTestUtils.setField(service,"commentAiProvider",provider);ReflectionTestUtils.setField(service,"commentsMapper",mapper);ReflectionTestUtils.setField(service,"commentService",comments);ReflectionTestUtils.setField(service,"articleMapper",mock(ArticleMapper.class));ReflectionTestUtils.setField(service,"emailService",mail);ReflectionTestUtils.setField(service,"emojiService",emojis);ReflectionTestUtils.setField(service,"objectMapper",json);ReflectionTestUtils.setField(service,"commentImageDataUrlResolver",new CommentImageDataUrlResolver());
  }
  static byte[] read(InputStream in)throws IOException{ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] bytes=new byte[4096];int n;while((n=in.read(bytes))!=-1)out.write(bytes,0,n);return out.toByteArray();}
  public void close(){release.countDown();worker.shutdownNow();server.stop(0);httpWorkers.shutdownNow();provider.close();if(officialTest!=null)officialTest.close();try{jdbc.execute("SHUTDOWN");}catch(org.springframework.dao.DataAccessException expected){}}
 }
}
