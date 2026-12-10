package com.zou.blog.web.controller.front;

import com.zou.blog.service.FriendApplications;
import com.zou.blog.service.LinksService;
import com.zou.blog.web.controller.admin.LinksController;
import com.zou.blog.web.interceptor.CsrfInterceptor;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.mock.web.MockHttpSession;
import static org.mockito.Mockito.mock;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class FriendsWorkflowTest {
    @Test
    void pendingLinksArePrivateAndOnlyOneReviewWins() throws Exception {
        DriverManagerDataSource ds = new DriverManagerDataSource("jdbc:h2:mem:friends;MODE=MySQL;DB_CLOSE_DELAY=-1","sa","");
        JdbcTemplate db = new JdbcTemplate(ds);
        db.execute("create table mayday_link_application(application_id int auto_increment primary key,link_name varchar(255),link_url varchar(255) unique,link_logo varchar(255),link_describe varchar(255))");
        db.execute("create table mayday_link(link_name varchar(255),link_url varchar(255),link_logo varchar(255),link_describe varchar(255))");
        FriendApplications applications = new FriendApplications(db);
        FriendsController front = new FriendsController(applications, mock(LinksService.class));
        LinksController admin = new LinksController();
        ReflectionTestUtils.setField(admin,"applications",applications);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(front,admin)
                .addMappedInterceptors(new String[]{"/admin/**"},new CsrfInterceptor()).build();
        for (String url : new String[]{"https://a.example","https://a.example/","https://b.example"}) {
            mvc.perform(post("/friends/apply").header("Host","blog.example").header("Origin","https://blog.example")
                    .param("linkName","测试站点").param("linkUrl",url).param("linkLogo","https://a.example/a.jpg").param("linkDescribe","测试"))
                .andExpect(redirectedUrl("/friends#apply"));
        }
        assertThat(applications.pending()).hasSize(2);
        assertThat(db.queryForObject("select count(*) from mayday_link",Integer.class)).isZero();
        int id=applications.pending().get(0).getLinkId();
        mvc.perform(post("/admin/links/review").param("id",String.valueOf(id)).param("approve","true")).andExpect(status().isForbidden());
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(CsrfInterceptor.TOKEN_SESSION_KEY,"test");
        mvc.perform(post("/admin/links/review").session(session).param("_csrf","test").param("id",String.valueOf(id)).param("approve","true"))
                .andExpect(redirectedUrl("/admin/links"));
        TransactionTemplate tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
        assertThat(tx.execute(s -> Boolean.valueOf(applications.review(id,true))).booleanValue()).isFalse();
        int rejected=applications.pending().get(0).getLinkId();
        mvc.perform(post("/admin/links/review").session(session).param("_csrf","test").param("id",String.valueOf(rejected)).param("approve","false"))
                .andExpect(redirectedUrl("/admin/links"));
        assertThat(applications.pending()).isEmpty();
        assertThat(db.queryForList("select link_url from mayday_link",String.class)).containsExactly("https://a.example/");
    }
}
