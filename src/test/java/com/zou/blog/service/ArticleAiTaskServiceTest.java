package com.zou.blog.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zou.blog.mapper.custom.ArticleAiTaskMapper;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.server.ResponseStatusException;
import javax.servlet.http.Cookie;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ArticleAiTaskServiceTest {
    @Test void publicHttpSubmissionReturnsATaskAndTheOwnerCanRetrieveItsPersistedAnswer() throws Exception {
        try(Fixture f=new Fixture()) {
            CountDownLatch started=new CountDownLatch(1),release=new CountDownLatch(1);
            when(f.ai.answer(anyInt(),anyString(),anyList(),any())).thenAnswer(call->{started.countDown();assertTrue(release.await(3,TimeUnit.SECONDS));return "完整回答";});
            com.zou.blog.web.controller.front.ArticleAiChatController controller=new com.zou.blog.web.controller.front.ArticleAiChatController();
            org.springframework.test.util.ReflectionTestUtils.setField(controller,"articleAiTasks",f.service);
            org.springframework.test.util.ReflectionTestUtils.setField(controller,"publicAiGuard",f.guard);
            org.springframework.test.web.servlet.MockMvc mvc=org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup(controller).build();
            javax.servlet.http.Cookie owner=new Cookie("blog_client_id","owner-browser");String token=f.guard.issue(owner.getValue());
            String body="{\"articleId\":42,\"question\":\"解释本文\",\"history\":[],\"requestId\":\""+f.id+"\"}";
            org.springframework.test.web.servlet.MvcResult accepted=mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/ai-chat")
                    .cookie(owner).header("Origin","https://example.invalid").header("X-AI-PAGE-TOKEN",token)
                    .contentType("application/json").content(body)).andReturn();
            assertEquals(200,accepted.getResponse().getStatus());
            assertEquals(f.id,f.json.readTree(accepted.getResponse().getContentAsString()).path("taskId").asText());
            assertTrue(started.await(2,TimeUnit.SECONDS));release.countDown();f.workers.shutdown();assertTrue(f.workers.awaitTermination(3,TimeUnit.SECONDS));
            org.springframework.test.web.servlet.MvcResult done=mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/ai-chat/tasks/"+f.id)
                    .cookie(owner).header("Origin","https://example.invalid").header("X-AI-PAGE-TOKEN",token)).andReturn();
            assertEquals(200,done.getResponse().getStatus());
            assertEquals("完整回答",f.json.readTree(done.getResponse().getContentAsString()).path("answer").asText());
            verify(f.ai,times(1)).answer(anyInt(),anyString(),anyList(),any());
        }
    }

    @Test void closedPageAndRepeatedSubmissionDoNotDiscardOrRegenerateTheAnswer() throws Exception {
        try(Fixture f=new Fixture()) {
            CountDownLatch started=new CountDownLatch(1),release=new CountDownLatch(1);
            when(f.ai.answer(anyInt(),anyString(),anyList(),any())).thenAnswer(call->{started.countDown();assertTrue(release.await(3,TimeUnit.SECONDS));return "已生成的完整回答";});
            Map<String,Object> accepted=f.service.submit(42,"解释本文",Collections.emptyList(),f.id,f.request);
            assertEquals("PENDING",accepted.get("status"));assertTrue(started.await(2,TimeUnit.SECONDS));
            assertEquals("RUNNING",f.service.status(f.id,f.request).get("status"));
            // The page has gone away. A retry of the same saved request must only attach to the task.
            f.service.submit(42,"解释本文",Collections.emptyList(),f.id,f.request);
            assertThrows(ResponseStatusException.class,()->f.service.status(f.id,f.other));
            release.countDown();f.workers.shutdown();assertTrue(f.workers.awaitTermination(3,TimeUnit.SECONDS));
            Map<String,Object> result=f.service.status(f.id,f.request);
            assertEquals("DONE",result.get("status"));assertEquals("已生成的完整回答",result.get("answer"));
            assertEquals(1,f.jdbc.queryForObject("SELECT COUNT(*) FROM article_ai_task",Integer.class));
            verify(f.ai,times(1)).answer(anyInt(),anyString(),anyList(),any());
        }
    }

    @Test void pendingTaskCanBeRecoveredWithoutUsingTheOriginalHttpRequest() throws Exception {
        try(Fixture f=new Fixture()) {
            when(f.ai.answer(anyInt(),anyString(),anyList(),any())).thenReturn("恢复后的结果");
            ArticleAiTaskService queued=new ArticleAiTaskService(f.mapper,f.ai,f.guard,f.json,work->{});
            queued.submit(42,"解释本文",Collections.emptyList(),f.id,f.request);
            assertEquals("PENDING",f.mapper.find(f.id).getStatus());
            f.service.recover();f.workers.shutdown();assertTrue(f.workers.awaitTermination(3,TimeUnit.SECONDS));
            assertEquals("恢复后的结果",f.service.status(f.id,f.request).get("answer"));
        }
    }

    @Test void businessStatusIsIndependentOfWordsInASuccessfulAnswer() throws Exception {
        try (Fixture f = new Fixture()) {
            when(f.ai.answer(anyInt(),anyString(),anyList(),any())).thenReturn("如果未启用缓存，请检查配置。");
            f.service.submit(42,"缓存",Collections.emptyList(),f.id,f.request);
            f.workers.shutdown(); assertTrue(f.workers.awaitTermination(3,TimeUnit.SECONDS));
            Map<String,Object> result=f.service.status(f.id,f.request);
            assertEquals("DONE",result.get("status")); assertEquals("如果未启用缓存，请检查配置。",result.get("answer"));
        }
        try (Fixture f = new Fixture()) {
            when(f.ai.answer(anyInt(),anyString(),anyList(),any())).thenThrow(new ArticleAnswerException("图片生成失败"));
            f.service.submit(42,"画图",Collections.emptyList(),f.id,f.request);
            f.workers.shutdown(); assertTrue(f.workers.awaitTermination(3,TimeUnit.SECONDS));
            Map<String,Object> result=f.service.status(f.id,f.request);
            assertEquals("FAILED",result.get("status")); assertEquals("图片生成失败", result.get("message"));
        }
    }

    private static class Fixture implements AutoCloseable {
        final ObjectMapper json=new ObjectMapper();final ExecutorService workers=Executors.newSingleThreadExecutor();
        final AiChatService ai=mock(AiChatService.class);final PublicAiGuard guard=new PublicAiGuard("test-secret-with-at-least-32-characters","https://example.invalid");
        final JdbcTemplate jdbc;final ArticleAiTaskMapper mapper;final ArticleAiTaskService service;
        final String id=UUID.randomUUID().toString().replace("-","");
        final MockHttpServletRequest request=request("owner-browser"),other=request("another-browser");
        Fixture() throws Exception {
            DriverManagerDataSource ds=new DriverManagerDataSource("jdbc:h2:mem:article_"+id+";MODE=MySQL;DB_CLOSE_DELAY=-1","sa","");
            jdbc=new JdbcTemplate(ds);jdbc.execute("CREATE TABLE article_ai_task(task_id CHAR(32) PRIMARY KEY,owner_key CHAR(64),article_id INT,client_ip VARCHAR(45),request_json TEXT,status VARCHAR(16),result_json CLOB,created_at TIMESTAMP,updated_at TIMESTAMP)");
            MybatisConfiguration config=new MybatisConfiguration();config.setMapUnderscoreToCamelCase(true);config.addMapper(ArticleAiTaskMapper.class);
            MybatisSqlSessionFactoryBean factory=new MybatisSqlSessionFactoryBean();factory.setDataSource(ds);factory.setConfiguration(config);
            mapper=new SqlSessionTemplate(factory.getObject()).getMapper(ArticleAiTaskMapper.class);
            service=new ArticleAiTaskService(mapper,ai,guard,json,workers);
        }
        static MockHttpServletRequest request(String owner) {MockHttpServletRequest r=new MockHttpServletRequest();r.setCookies(new Cookie("blog_client_id",owner));r.setRemoteAddr("127.0.0.1");return r;}
        public void close(){workers.shutdownNow();}
    }
}
