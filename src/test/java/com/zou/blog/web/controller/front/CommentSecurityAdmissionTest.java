package com.zou.blog.web.controller.front;
import com.zou.blog.convert.CommentInfoConverter;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.service.*;
import org.junit.jupiter.api.*;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import javax.servlet.http.Cookie;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.any;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
class CommentSecurityAdmissionTest {
    PublicAiGuard guard=new PublicAiGuard("unit-test-public-secret-longer-than-32","http://localhost:8091");CommentInfoConverter converter=mock(CommentInfoConverter.class);CommentService comments=mock(CommentService.class);CommentSubmissionValidator validator=mock(CommentSubmissionValidator.class);MockMvc mvc;
    @BeforeEach void setup()throws Exception {FrontCommentController controller=new FrontCommentController();ReflectionTestUtils.setField(controller,"publicAiGuard",guard);ReflectionTestUtils.setField(controller,"commentInfoConverter",converter);ReflectionTestUtils.setField(controller,"commentService",comments);ReflectionTestUtils.setField(controller,"commentSubmissionValidator",validator);Comments c=new Comments();c.setContent("normal");c.setId(7);when(converter.map(any())).thenReturn(c);mvc=MockMvcBuilders.standaloneSetup(controller).setControllerAdvice(new PublicAiExceptionHandler()).build();}
    @Test void forgedRequestsAreRejectedBeforeValidationGeolocationOrPersistence()throws Exception {mvc.perform(post("/comments").param("parentCommentId","-1").header("Origin","https://evil.example")).andExpect(status().isForbidden()).andExpect(jsonPath("$.success").value(false)).andExpect(jsonPath("$.message").isNotEmpty());verifyNoInteractions(validator,converter,comments);}
    @Test void signedRequestsPassAndRateErrorsKeep429AndPublicMessage()throws Exception {for(int i=0;i<11;i++){ResultActions result=mvc.perform(post("/comments").param("parentCommentId","-1").cookie(new Cookie("blog_client_id","test-browser-client")).header("Origin","http://localhost:8091").header("X-AI-PAGE-TOKEN",guard.issue("test-browser-client")));if(i<10)result.andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true));else result.andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.success").value(false)).andExpect(jsonPath("$.message").isNotEmpty());}verify(comments,times(10)).save(any(),org.mockito.ArgumentMatchers.eq(-1));}
}
