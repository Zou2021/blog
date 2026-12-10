package com.zou.blog.email;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.zou.blog.mapper.custom.*;
import com.zou.blog.mapper.generator.ArticleMapper;
import com.zou.blog.model.domain.*;
import com.zou.blog.model.enums.CommentAuditStatus;
import com.zou.blog.service.*;
import com.zou.blog.service.impl.CommentServiceImpl;
import com.zou.blog.service.support.CommentCacheInvalidator;
import com.zou.blog.util.CommentAuditStatusCodec;
import org.junit.jupiter.api.*;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BlockedCommentNotificationIntegrationTest {
 JdbcTemplate jdbc;CommentsMapper rows;CommentService comments;DataSourceTransactionManager tx;
 EmailNotificationDeliveryService delivery;ArticleMapper articles;
 @BeforeEach void setup()throws Exception{
  DriverManagerDataSource ds=new DriverManagerDataSource("jdbc:h2:mem:blocked_"+UUID.randomUUID().toString().replace("-","")+";MODE=MySQL;DB_CLOSE_DELAY=-1","sa","");jdbc=new JdbcTemplate(ds);tx=new DataSourceTransactionManager(ds);
  jdbc.execute("CREATE TABLE article_comments(id INT AUTO_INCREMENT PRIMARY KEY,nickname VARCHAR(100),email VARCHAR(255),content CLOB,create_time TIMESTAMP,blog_id INT,is_visible INT,avatar VARCHAR(500),blog_url VARCHAR(500),province VARCHAR(255),ip VARCHAR(2048),update_time TIMESTAMP,sort INT,parent_id INT,parent_name VARCHAR(100))");
  jdbc.execute("CREATE TABLE email_notification(id BIGINT AUTO_INCREMENT PRIMARY KEY,idempotency_key VARCHAR(128) UNIQUE,notification_type VARCHAR(48),comment_id INT,recipient VARCHAR(255),subject VARCHAR(255),html_content CLOB,status VARCHAR(20),retry_count INT,max_retries INT,next_retry_time TIMESTAMP,last_error VARCHAR(1000),sent_time TIMESTAMP,create_time TIMESTAMP,update_time TIMESTAMP)");
  MybatisConfiguration conf=new MybatisConfiguration();conf.setMapUnderscoreToCamelCase(true);conf.addMapper(CommentsMapper.class);conf.addMapper(EmailNotificationMapper.class);MybatisSqlSessionFactoryBean factory=new MybatisSqlSessionFactoryBean();factory.setDataSource(ds);factory.setConfiguration(conf);SqlSessionTemplate session=new SqlSessionTemplate(factory.getObject());rows=session.getMapper(CommentsMapper.class);
  EmailNotificationService queue=new EmailNotificationService();delivery=mock(EmailNotificationDeliveryService.class);ReflectionTestUtils.setField(queue,"emailNotificationMapper",session.getMapper(EmailNotificationMapper.class));ReflectionTestUtils.setField(queue,"deliveryService",delivery);EmailServiceImpl mail=new EmailServiceImpl();ReflectionTestUtils.setField(mail,"emailNotificationService",queue);
  articles=mock(ArticleMapper.class);Article article=new Article();article.setId(42);article.setArticleTitle("留言板");when(articles.selectById(42)).thenReturn(article);
  CommentServiceImpl service=new CommentServiceImpl();org.springframework.test.util.ReflectionTestUtils.setField(service, "imageUsage", org.mockito.Mockito.mock(com.zou.blog.service.image.ImageUsageIndex.class));
        ReflectionTestUtils.setField(service,"commentsMapper",rows);ReflectionTestUtils.setField(service,"baseMapper",rows);ReflectionTestUtils.setField(service,"commentCacheInvalidator",mock(CommentCacheInvalidator.class));ReflectionTestUtils.setField(service,"aiCommentTaskService",mock(AiCommentTaskService.class));ReflectionTestUtils.setField(service,"blockedCommentNotification",new BlockedCommentNotification(articles,mail));
  ProxyFactory proxy=new ProxyFactory(service);proxy.setInterfaces(CommentService.class);proxy.addAdvice(new TransactionInterceptor(tx,new AnnotationTransactionAttributeSource()));comments=(CommentService)proxy.getProxy();seed(7,-1,"guest:127.0.0.1");
 }
 void seed(int id,int parent,String origin){Comments c=new Comments();c.setId(id);c.setParentId(parent);c.setBlogId(42);c.setNickname("<读者>");c.setContent("待复核内容<script>alert(1)</script><a href=\"https://evil.invalid\">外链</a><img src=\"https://tracking.invalid/pixel.png\"><img src=\"https://media.example.com/img/example.png\">");c.setIsVisible(0);c.setIp(CommentAuditStatusCodec.encode(origin,CommentAuditStatus.PENDING,null));rows.insert(c);}
 int count(){return jdbc.queryForObject("SELECT COUNT(*) FROM email_notification",Integer.class);}
 @Test void rootAndReplyEachQueueOneReviewMailAfterCommit(){
  seed(8,7,"guest:127.0.0.2");for(int id:Arrays.asList(7,8))assertTrue(comments.transitionAuditStatus(id,CommentAuditStatus.REJECTED,"外链<script>原因</script>",CommentAuditStatus.PENDING));
  assertEquals(2,count());assertEquals(2,jdbc.queryForObject("SELECT COUNT(*) FROM email_notification WHERE recipient='owner@example.invalid' AND notification_type='BLOGGER_COMMENT_BLOCKED'",Integer.class));
  String body=jdbc.queryForObject("SELECT html_content FROM email_notification WHERE comment_id=8",String.class);assertTrue(body.contains("被屏蔽的回复"));assertTrue(body.contains("admin/comments?commentId=8"));assertFalse(body.contains("<script>"));assertFalse(body.contains("href=\"https://evil.invalid"));assertFalse(body.contains("src=\"https://tracking.invalid"));assertTrue(body.contains("&lt;script&gt;原因"));verify(delivery,times(2)).deliverAsync(anyLong());
  assertFalse(comments.transitionAuditStatus(7,CommentAuditStatus.REJECTED,"again",CommentAuditStatus.PENDING));assertTrue(comments.updateAuditStatus(7,CommentAuditStatus.REJECTED,"again"));assertEquals(2,count());verifyNoMoreInteractions(delivery);
 }
 @Test void transactionRollbackPublishesNeitherBlockedStateNorEmail(){
  new TransactionTemplate(tx).execute(s->{assertTrue(comments.transitionAuditStatus(7,CommentAuditStatus.REJECTED,"reason",CommentAuditStatus.PENDING));assertEquals(1,count());verifyNoInteractions(delivery);s.setRollbackOnly();return null;});
  assertEquals(0,count());assertEquals(CommentAuditStatus.PENDING,CommentAuditStatusCodec.decode(rows.selectById(7).getIp(),rows.selectById(7).getIsVisible()));verifyNoInteractions(delivery);
 }
 @Test void noDispatchUntilTheOuterTransactionCommits(){new TransactionTemplate(tx).execute(s->{assertTrue(comments.transitionAuditStatus(7,CommentAuditStatus.REJECTED,"reason",CommentAuditStatus.PENDING));verifyNoInteractions(delivery);return null;});assertEquals(1,count());verify(delivery).deliverAsync(anyLong());}
 @Test void competingRejectionsCannotDuplicateTheAlert()throws Exception{ExecutorService pool=Executors.newFixedThreadPool(2);try{Future<Boolean> a=pool.submit(()->comments.transitionAuditStatus(7,CommentAuditStatus.REJECTED,"a",CommentAuditStatus.PENDING));Future<Boolean>b=pool.submit(()->comments.transitionAuditStatus(7,CommentAuditStatus.REJECTED,"b",CommentAuditStatus.PENDING));assertNotEquals(a.get(8,TimeUnit.SECONDS),b.get(8,TimeUnit.SECONDS));assertEquals(1,count());verify(delivery).deliverAsync(anyLong());}finally{pool.shutdownNow();}}
 @Test void administratorBlockingAndMissingArticleStillNotifyButAiRepliesDoNot(){when(articles.selectById(42)).thenReturn(null);assertTrue(comments.updateAuditStatus(7,CommentAuditStatus.REJECTED,"管理员屏蔽"));assertEquals(1,count());seed(9,7,"ai:127.0.0.1");assertTrue(comments.updateAuditStatus(9,CommentAuditStatus.REJECTED,"隐藏AI回复"));assertEquals(1,count());}
 @AfterEach void close(){try{jdbc.execute("SHUTDOWN");}catch(Exception ignored){}}
}
