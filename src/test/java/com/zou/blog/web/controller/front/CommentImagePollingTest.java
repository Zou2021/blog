package com.zou.blog.web.controller.front;

import com.zou.blog.convert.CommentInfoConverter;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.service.CommentService;
import com.zou.blog.service.CommentSubmissionValidator;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class CommentImagePollingTest {
    @Test
    void imageRequestsGetAnExtendedPollingBudgetAndOrdinaryCommentsKeepTheOldBudget() throws Exception {
        for (String text : new String[]{"主播主播，可以生成一张在农村、夕阳和猫的照片吗？", "这篇文章解释得很清楚"}) {
            FrontCommentController controller = new FrontCommentController();
            CommentInfoConverter converter = mock(CommentInfoConverter.class);
            CommentService comments = mock(CommentService.class);
            CommentSubmissionValidator validator = mock(CommentSubmissionValidator.class);
            Comments comment = new Comments();comment.setId(7);comment.setContent(text);
            when(converter.map(any())).thenReturn(comment);
            ReflectionTestUtils.setField(controller,"commentInfoConverter",converter);
            ReflectionTestUtils.setField(controller,"commentService",comments);
            ReflectionTestUtils.setField(controller,"commentSubmissionValidator",validator);
            ReflectionTestUtils.setField(controller,"publicAiGuard",mock(com.zou.blog.service.PublicAiGuard.class));
            MockMvc mvc = MockMvcBuilders.standaloneSetup(controller).build();
            mvc.perform(post("/comments").param("parentCommentId","-1"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.imageRequested").value(text.startsWith("主播")));
            verify(comments).save(comment,-1);
        }
    }
}
