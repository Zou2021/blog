package com.zou.blog.convert;

import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.domain.User;
import com.zou.blog.model.dto.MaydayConst;
import com.zou.blog.model.enums.CommentAuditStatus;
import com.zou.blog.util.CommentAuditStatusCodec;
import com.zou.blog.util.CommentOrigin;
import com.zou.blog.web.interceptor.CsrfInterceptor;
import org.springframework.web.server.ResponseStatusException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import static org.junit.jupiter.api.Assertions.*;

class CommentInfoConverterIdentityTest {
    private final CommentInfoConverter converter = new CommentInfoConverter() { };

    /**
     * 提交字段改不了服务端写入的来源前缀。
     *
     * <p>注意身份标签不在这条防线内：标签由 avatar 决定，而 avatar 在提交时按 QQ
     * 固定，所以填上博主的 QQ 就能拿到「博主」标签。这是刻意的取舍——真正需要
     * 权限的地方看的是 owner: 前缀，而它只能由登录态写入。</p>
     */
    @Test
    void guestCannotClaimOwnerOrAiOriginThroughAnySubmittedField() throws Exception {
        MockHttpServletRequest request = request();
        request.setParameter("email", "owner@example.invalid");
        request.setParameter("nickname", "AI小助手");
        request.setParameter("avatar", "https://media.example.com/img/zxf-hq/mine.jpg");
        request.setParameter("ip", "owner:127.0.0.1");
        request.setParameter("authorRole", "owner");
        Comments result = converter.map(request);
        assertEquals("guest", CommentOrigin.role(result.getIp()));
        assertFalse(CommentOrigin.isOwner(result.getIp()));
        assertEquals("AI小助手", result.getNickname());
    }

    /**
     * 2026-09-30 线上：访客昵称「૮₍ •͈⚇•͈ ₎ა♡叁拾玖」入库成了「&bull;」，页面（th:text 再转义一次）直接显示出实体，
     * 组合字符 U+0348 挂到分号上变成方块。昵称按原文入库，由各输出端负责转义。
     */
    @Test
    void nicknameIsStoredAsTypedWithoutHtmlEntities() throws Exception {
        MockHttpServletRequest request = request();
        request.setParameter("nickname", "  ૮₍ •͈⚇•͈ ₎ა♡叁拾玖  ");
        assertEquals("૮₍ •͈⚇•͈ ₎ა♡叁拾玖", converter.map(request).getNickname());

        MockHttpServletRequest markup = request();
        markup.setParameter("nickname", "Tom & <Jerry>");
        // 原样保存；模板 th:text、前端 escapeCommentHtml、邮件 escapeHtml 输出时各自转义
        assertEquals("Tom & <Jerry>", converter.map(markup).getNickname());

        MockHttpServletRequest blank = request();
        blank.setParameter("nickname", "   ");
        assertEquals("匿名用户", converter.map(blank).getNickname());
    }

    @Test
    void loggedInOwnerIdentityComesFromSessionAndSurvivesModerationUpdates() throws Exception {
        MockHttpServletRequest request = request();
        User owner = new User();
        owner.setUserId(1);
        owner.setUserDisplayName("真实博主");
        owner.setUserEmail("owner@example.com");
        request.getSession().setAttribute(MaydayConst.USER_SESSION_KEY, owner);
        request.getSession().setAttribute(CsrfInterceptor.TOKEN_SESSION_KEY, "session-token");
        request.addHeader(CsrfInterceptor.TOKEN_HEADER, "session-token");
        Comments result = converter.map(request);
        assertEquals("真实博主", result.getNickname());
        assertEquals("owner@example.com", result.getEmail());
        String approved = CommentAuditStatusCodec.encode(result.getIp(), CommentAuditStatus.APPROVED, null);
        assertTrue(CommentOrigin.isOwner(approved));
        assertEquals(CommentAuditStatus.APPROVED, CommentAuditStatusCodec.decode(approved, 1));
    }

    @Test
    void loggedInOwnerCommentsUseTheSiteOwnerAvatarNotTheAdminPortrait() throws Exception {
        MockHttpServletRequest request = ownerRequest();
        request.setParameter("qq", CommentOrigin.OWNER_QQ);
        Comments result = converter.map(request);
        assertTrue(CommentOrigin.isOwner(result.getIp()));
        // 后台账号头像是另一张图，评论区统一用固定的博主头像
        assertEquals(CommentOrigin.OWNER_AVATAR, result.getAvatar());
        assertEquals(CommentOrigin.ROLE_OWNER, CommentOrigin.role(result.getIp(), result.getAvatar()));
    }

    /**
     * 2026-09-23 线上事故：博主登录着后台，在同一个浏览器里用别的 QQ 试访客留言，
     * 三条都被记成了「博主」、头像还换成了后台账号头像。表单里明确填了别人的 QQ 时按访客记。
     */
    @Test
    void loggedInOwnerPostingWithAnotherQqIsRecordedAsThatVisitor() throws Exception {
        MockHttpServletRequest request = ownerRequest();
        request.setParameter("qq", "368134683");
        request.setParameter("nickname", "访客小张");
        request.setParameter("avatar", "https://q1.qlogo.cn/g?b=qq&nk=368134683&s=100");
        Comments result = converter.map(request);
        assertFalse(CommentOrigin.isOwner(result.getIp()));
        assertEquals("访客小张", result.getNickname());
        assertEquals("https://q1.qlogo.cn/g?b=qq&nk=368134683&s=100", result.getAvatar());
        assertEquals(CommentOrigin.ROLE_GUEST, CommentOrigin.role(result.getIp(), result.getAvatar()));
    }

    @Test
    void loggedInOwnerPostingAsSpouseQqGetsTheSpouseIdentity() throws Exception {
        MockHttpServletRequest request = ownerRequest();
        request.setParameter("qq", CommentOrigin.SPOUSE_QQ);
        Comments result = converter.map(request);
        assertFalse(CommentOrigin.isOwner(result.getIp()));
        assertEquals(CommentOrigin.ROLE_SPOUSE, CommentOrigin.role(result.getIp(), result.getAvatar()));
    }

    private MockHttpServletRequest ownerRequest() {
        MockHttpServletRequest request = request();
        User owner = new User();
        owner.setUserId(9);
        owner.setUserDisplayName("Mayday");
        owner.setUserPortrait("http://p1.music.126.net/some-portrait.jpg?param=180y180");
        request.getSession().setAttribute(MaydayConst.USER_SESSION_KEY, owner);
        request.getSession().setAttribute(CsrfInterceptor.TOKEN_SESSION_KEY, "session-token");
        request.addHeader(CsrfInterceptor.TOKEN_HEADER, "session-token");
        return request;
    }

    @Test
    void crossSiteSubmissionCannotUseTheLoggedInOwnerSession() {
        MockHttpServletRequest request = request();
        User owner = new User();
        owner.setUserId(1);
        request.getSession().setAttribute(MaydayConst.USER_SESSION_KEY, owner);
        request.getSession().setAttribute(CsrfInterceptor.TOKEN_SESSION_KEY, "session-token");
        assertThrows(ResponseStatusException.class, () -> converter.map(request));
    }

    @Test
    void aiOriginSurvivesAuditEncodingWithoutExposingItAsAReason() {
        String stored = CommentAuditStatusCodec.encode(CommentOrigin.ai("127.0.0.1"),
                CommentAuditStatus.AI_REPLIED, null);
        assertTrue(CommentOrigin.isAi(stored));
        assertNull(CommentAuditStatusCodec.extractReason(stored));
        assertEquals(CommentAuditStatus.AI_REPLIED, CommentAuditStatusCodec.decode(stored,
                CommentAuditStatus.AI_REPLIED.getCode()));
    }

    private MockHttpServletRequest request() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("127.0.0.1");
        request.setParameter("blogid", "1");
        request.setParameter("blogUrl", "about");
        request.setParameter("parentId", "-1");
        request.setParameter("content", "hello");
        request.setParameter("email", "guest@example.com");
        request.setParameter("nickname", "guest");
        return request;
    }
}
