package com.zou.blog.web.controller.front;

import com.github.pagehelper.PageInfo;
import com.zou.blog.model.domain.ArticleCustom;
import com.zou.blog.service.ArticleService;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Collections;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * RSS 输出最近 20 篇全文（约 800 KB，gzip 后 200 KB），订阅器定时轮询。
 * 内容没变时，带 If-None-Match 来的轮询应当只拿到 304，不再重传全文。
 */
class FeedConditionalGetTest {

    @Test
    void unchangedFeedAnswers304ToAConditionalPoll() throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controllerWith(article("<p>正文</p>"))).build();

        String etag = mvc.perform(get("/feed"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("<rss")))
                .andReturn().getResponse().getHeader("ETag");
        assertNotNull(etag);

        mvc.perform(get("/feed").header("If-None-Match", etag))
                .andExpect(status().isNotModified());
        // nginx 压缩响应时会把强 ETag 改成弱的（W/ 前缀），订阅器回传的就是弱的
        mvc.perform(get("/feed").header("If-None-Match", "W/" + etag))
                .andExpect(status().isNotModified());
    }

    @Test
    void changedArticleInvalidatesTheOldEtag() throws Exception {
        String etag = MockMvcBuilders.standaloneSetup(controllerWith(article("<p>旧正文</p>"))).build()
                .perform(get("/feed")).andReturn().getResponse().getHeader("ETag");

        MockMvcBuilders.standaloneSetup(controllerWith(article("<p>改过的正文</p>"))).build()
                .perform(get("/feed").header("If-None-Match", etag))
                .andExpect(status().isOk());
    }

    @Test
    void feedAliasesThatAggregatorsProbeAllServeTheFeed() throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controllerWith(article("<p>正文</p>"))).build();
        for (String path : new String[]{"/rss.xml", "/rss2.xml", "/feed/atom", "/index.xml", "/atom.xml"}) {
            mvc.perform(get(path)).andExpect(status().isOk())
                    .andExpect(content().string(org.hamcrest.Matchers.containsString("<rss")));
        }
    }

    private static ArticleTaxonomyController controllerWith(ArticleCustom article) {
        ArticleService articles = mock(ArticleService.class);
        when(articles.findPageArticle(anyInt(), anyInt(), any()))
                .thenReturn(new PageInfo<>(Collections.singletonList(article)));
        ArticleTaxonomyController controller = new ArticleTaxonomyController();
        ReflectionTestUtils.setField(controller, "articleService", articles);
        ReflectionTestUtils.setField(controller, "feedService", new com.zou.blog.service.FeedService(articles));
        return controller;
    }

    private static ArticleCustom article(String content) {
        ArticleCustom article = new ArticleCustom();
        article.setArticleTitle("标题");
        article.setArticleUrl("abcdefghijk");
        article.setArticleContent(content);
        article.setArticleNewstime(new Date(0));
        return article;
    }
}
