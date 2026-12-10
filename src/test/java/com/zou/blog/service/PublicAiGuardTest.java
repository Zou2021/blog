package com.zou.blog.service;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.server.ResponseStatusException;
import javax.servlet.http.Cookie;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import com.total.ai.AiAdmission;
import static org.junit.jupiter.api.Assertions.*;

class PublicAiGuardTest {
    private final String secret="unit-test-nonce-secret-at-least-32-characters";
    private final PublicAiGuard guard=new PublicAiGuard(secret,"http://localhost:8091,http://127.0.0.1:8091");
    private MockHttpServletRequest page() {
        MockHttpServletRequest request=new MockHttpServletRequest();request.setRemoteAddr("203.0.113.8");
        request.addHeader("Origin","http://localhost:8091");request.setCookies(new Cookie("blog_client_id","unit-client-123"));request.addHeader("X-AI-PAGE-TOKEN",guard.issue("unit-client-123"));return request;
    }
    private void denied(MockHttpServletRequest request) {assertEquals(403,assertThrows(ResponseStatusException.class,()->guard.verify(request)).getRawStatusCode());}
    @Test void acceptsCookieBoundNonceAndDoesNotTreatItAsOwnerCsrf() {MockHttpServletRequest r=page();guard.verify(r);assertNull(r.getHeader("X-CSRF-TOKEN"));guard.comment(r,"正常留言");}
    @Test void missingNonceOrCookieOrCrossCookieCannotInvoke() {
        MockHttpServletRequest r=page();r.removeHeader("X-AI-PAGE-TOKEN");denied(r);
        r=page();r.setCookies();denied(r);r=page();r.setCookies(new Cookie("blog_client_id","another-client-123"));denied(r);
    }
    @Test void rejectsForeignAndForgedOriginsEvenWithValidNonce() {for(String origin:new String[]{"https://evil.example","http://localhost:8091.evil.example","http://localhost:8091@evil.example","null","http://www.blog.example.com"}){MockHttpServletRequest r=page();r.removeHeader("Origin");r.addHeader("Origin",origin);denied(r);}}
    @Test void acceptsSameOriginRefererWhenBrowserOmitsOrigin() {MockHttpServletRequest r=page();r.removeHeader("Origin");r.addHeader("Referer","http://localhost:8091/article/1");guard.verify(r);}
    @Test void rejectsTamperedMalformedExpiredAndFutureNonces() throws Exception {
        for(String token:new String[]{"invalid","0.fake",guard.issue("unit-client-123")+"x",signedHour(-24),signedHour(1)}) {MockHttpServletRequest r=page();r.removeHeader("X-AI-PAGE-TOKEN");r.addHeader("X-AI-PAGE-TOKEN",token);denied(r);}
    }
    private String signedHour(int offset) throws Exception {long hour=System.currentTimeMillis()/3600000L+offset;Mac mac=Mac.getInstance("HmacSHA256");mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));return hour+"."+Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(("unit-client-123|"+hour).getBytes(StandardCharsets.UTF_8)));}
    @Test void activeLimitIsHeldUntilCompletionAndCloseIsIdempotent() {AiAdmission.Lease a=guard.article(page(),"解释文章"),b=guard.article(page(),"继续解释");assertEquals(429,assertThrows(ResponseStatusException.class,()->guard.article(page(),"再解释")).getRawStatusCode());a.close();a.close();try(AiAdmission.Lease c=guard.article(page(),"解释")){}b.close();}
    @Test void imageBudgetAndTextBudgetAreIndependentAndForwardedIpCannotBypass() {for(int i=0;i<2;i++){MockHttpServletRequest r=page();r.addHeader("X-Forwarded-For","198.51.100."+i);try(AiAdmission.Lease ignored=guard.article(r,"生成一张猫的照片")) {guard.articleImage(r,1);}}assertEquals(429,assertThrows(ResponseStatusException.class,()->guard.articleImage(page(),1)).getRawStatusCode());try(AiAdmission.Lease ignored=guard.article(page(),"解释文章")) {}}
    @Test void commentLimitAppliesBeforeBackgroundAiWork() {for(int i=0;i<10;i++)guard.comment(page(),"普通评论");assertEquals(429,assertThrows(ResponseStatusException.class,()->guard.comment(page(),"普通评论")).getRawStatusCode());}
    @Test void semanticImageQuotaUsesStoredIpAndDoesNotChargeRetriesAgain(){
        com.zou.blog.model.domain.Comments first=new com.zou.blog.model.domain.Comments();first.setId(101);first.setIp("guest:203.0.113.8||7");
        for(int i=0;i<8;i++)guard.commentImage(first);
        com.zou.blog.model.domain.Comments second=new com.zou.blog.model.domain.Comments();second.setId(102);second.setIp("owner:203.0.113.8||7");guard.commentImage(second);
        com.zou.blog.model.domain.Comments third=new com.zou.blog.model.domain.Comments();third.setId(103);third.setIp("guest:203.0.113.8||7");
        assertEquals(429,assertThrows(ResponseStatusException.class,()->guard.commentImage(third)).getRawStatusCode());
    }

}
