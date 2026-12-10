package com.zou.blog.web.interceptor;
import com.zou.blog.service.PublicAiGuard;
import com.zou.blog.model.dto.MaydayConst;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.*;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.method.HandlerMethod;
import javax.servlet.http.Cookie;
import static org.junit.jupiter.api.Assertions.*;
class IndexInterceptorAiTokenTest {
 public void page(){}
 @Test void signedPageTokenDoesNotReplaceOwnerSessionCsrf()throws Exception {
  PublicAiGuard guard=new PublicAiGuard("test-secret-with-at-least-32-characters","http://localhost:8091");IndexInterceptor interceptor=new IndexInterceptor();ReflectionTestUtils.setField(interceptor,"publicAiGuard",guard);
  MockHttpServletRequest r=new MockHttpServletRequest("GET","/comments");r.setCookies(new Cookie("blog_client_id","unit-client-123"));r.getSession().setAttribute(MaydayConst.USER_SESSION_KEY,new Object());r.getSession().setAttribute(CsrfInterceptor.TOKEN_SESSION_KEY,"owner-session-only-csrf");MockHttpServletResponse response=new MockHttpServletResponse();
  assertTrue(interceptor.preHandle(r,response,new HandlerMethod(this,getClass().getMethod("page"))));assertEquals("owner-session-only-csrf",r.getAttribute("commentCsrfToken"));String page=(String)r.getAttribute("aiRequestToken");assertNotNull(page);assertFalse(page.isEmpty());assertNotEquals(r.getAttribute("commentCsrfToken"),page);r.addHeader("Origin","http://localhost:8091");r.addHeader("X-AI-PAGE-TOKEN",page);guard.verify(r);assertEquals("private, no-store",response.getHeader("Cache-Control"));
 }
 @Test void malformedOldClientIdGetsAUsableNewCookieAndSignedNonce()throws Exception {IndexInterceptor interceptor=new IndexInterceptor();ReflectionTestUtils.setField(interceptor,"publicAiGuard",new PublicAiGuard("test-secret-with-at-least-32-characters","http://localhost:8091"));MockHttpServletRequest r=new MockHttpServletRequest("GET","/comments");r.setCookies(new Cookie("blog_client_id","bad"));MockHttpServletResponse response=new MockHttpServletResponse();interceptor.preHandle(r,response,new HandlerMethod(this,getClass().getMethod("page")));assertTrue(((String)r.getAttribute("clientId")).startsWith("cid_"));assertFalse(((String)r.getAttribute("aiRequestToken")).isEmpty());assertNotNull(response.getCookie("blog_client_id"));}
}
