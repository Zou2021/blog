package com.zou.blog.service.impl;

import com.zou.blog.model.domain.Comments;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CommentServiceImplLocationTest {

    @Test
    void listKeepsDatabaseLocationUnchanged() {
        CommentServiceImpl service = new CommentServiceImpl();
        Comments comment = new Comments();
        comment.setContent("数据库内容");
        comment.setProvince("北京市北京市朝阳区");

        ReflectionTestUtils.invokeMethod(
                service,
                "handleAddress",
                Collections.singletonList(comment));

        assertEquals("北京市北京市朝阳区", comment.getProvince());
    }
}
