package com.zou.blog.service.impl;

import com.zou.blog.convert.CommentInfoConverter;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.enums.CommentAuditStatus;
import com.zou.blog.util.CommentAuditStatusCodec;
import com.zou.blog.util.CommentOrigin;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 博主/博主夫人标签的身份判定。
 *
 * <p>身份靠 avatar 一列承载：提交时按 QQ 把两人的头像固定下来，渲染时一次字符串
 * 比较即可出标签。这里锁住写入端的固定规则和读取端的判定规则。</p>
 */
class CommentAuthorBadgeTest {

    private static final String GUEST_AVATAR = "https://q1.qlogo.cn/g?b=qq&nk=368134683&s=100";

    private final CommentInfoConverter converter = new CommentInfoConverter() { };

    // ---------- 写入端：按 QQ 固定头像 ----------

    @Test
    void ownerAndSpouseQqGetTheirFixedAvatarAtSubmission() throws Exception {
        Comments owner = converter.map(request(CommentOrigin.OWNER_QQ, GUEST_AVATAR));
        Comments spouse = converter.map(request(CommentOrigin.SPOUSE_QQ, GUEST_AVATAR));

        assertEquals(CommentOrigin.OWNER_AVATAR, owner.getAvatar());
        assertEquals(CommentOrigin.SPOUSE_AVATAR, spouse.getAvatar());
        // 头像是服务端认可的，不该被记成冒用来源
        assertFalse(CommentOrigin.isGuest(owner.getIp()));
        assertFalse(CommentOrigin.isGuest(spouse.getIp()));
    }

    @Test
    void spouseQqIsStoredUnderHerSiteNicknameWhateverTheFormSays() throws Exception {
        // 前端填 QQ 后会按 QQ 资料带出她的 QQ 昵称，入库前要改写成站里用的名字
        MockHttpServletRequest byField = request(CommentOrigin.SPOUSE_QQ, GUEST_AVATAR);
        byField.setParameter("nickname", "莫非万里");
        MockHttpServletRequest byEmail = request(null, GUEST_AVATAR);
        byEmail.setParameter("nickname", "莫非万里");
        byEmail.setParameter("email", CommentOrigin.SPOUSE_QQ + "@qq.com");

        assertEquals(CommentOrigin.SPOUSE_NICKNAME, converter.map(byField).getNickname());
        assertEquals(CommentOrigin.SPOUSE_NICKNAME, converter.map(byEmail).getNickname());
        assertEquals("琪", CommentOrigin.SPOUSE_NICKNAME);
    }

    @Test
    void otherVisitorsAndTheOwnerQqKeepTheNicknameTheyTyped() throws Exception {
        MockHttpServletRequest guest = request("368134683", GUEST_AVATAR);
        guest.setParameter("nickname", "路过的人");
        MockHttpServletRequest owner = request(CommentOrigin.OWNER_QQ, GUEST_AVATAR);
        owner.setParameter("nickname", "Mayday");

        assertEquals("路过的人", converter.map(guest).getNickname());
        assertEquals("Mayday", converter.map(owner).getNickname());
    }

    @Test
    void ordinaryVisitorKeepsTheirOwnAvatar() throws Exception {
        Comments guest = converter.map(request("368134683", GUEST_AVATAR));

        assertEquals(GUEST_AVATAR, guest.getAvatar());
        assertFalse(CommentOrigin.isGuest(guest.getIp()));
    }

    @Test
    void qqFallsBackToTheAutoFilledEmailWhenTheFieldIsMissing() throws Exception {
        // 浏览器缓存了不带 qq 字段的旧版页面时的兜底
        MockHttpServletRequest request = request(null, GUEST_AVATAR);
        request.setParameter("email", CommentOrigin.SPOUSE_QQ + "@qq.com");

        assertEquals(CommentOrigin.SPOUSE_AVATAR, converter.map(request).getAvatar());
    }

    @Test
    void reservedAvatarPastedWithoutTheMatchingQqIsMarkedAsAGuest() throws Exception {
        Comments submitted = converter.map(request("368134683", CommentOrigin.SPOUSE_AVATAR));
        submitted.setIp(CommentAuditStatusCodec.encode(
                submitted.getIp(), CommentAuditStatus.APPROVED, null));

        handleAddress(Collections.singletonList(submitted));

        assertEquals(CommentOrigin.ROLE_GUEST, submitted.getAuthorRole());
    }

    // ---------- 读取端：按头像出标签 ----------

    @Test
    void storedAvatarsDecideTheBadge() {
        Comments owner = stored(CommentOrigin.OWNER_AVATAR, "116.22.22.76");
        Comments spouse = stored(CommentOrigin.SPOUSE_AVATAR, "218.20.32.122");
        Comments guest = stored(GUEST_AVATAR, "218.20.32.122");

        handleAddress(Arrays.asList(owner, spouse, guest));

        assertEquals(CommentOrigin.ROLE_OWNER, owner.getAuthorRole());
        assertEquals(CommentOrigin.ROLE_SPOUSE, spouse.getAuthorRole());
        assertEquals(CommentOrigin.ROLE_GUEST, guest.getAuthorRole());
    }

    @Test
    void legacyCommentWithoutStoredIpStillGetsTheBadge() {
        Comments spouse = stored(CommentOrigin.SPOUSE_AVATAR, null);

        handleAddress(Collections.singletonList(spouse));

        assertEquals(CommentOrigin.ROLE_SPOUSE, spouse.getAuthorRole());
    }

    @Test
    void loggedInOwnerKeepsBadgeWithAPortraitThatIsNotTheFixedAvatar() {
        Comments comment = stored(
                "http://p1.music.126.net/NuOeuoJBN-dNVtKEpMU3kw==/109951165566568772.jpg", null);
        comment.setIp(CommentAuditStatusCodec.encode(
                CommentOrigin.owner("116.22.22.76"), CommentAuditStatus.APPROVED, null));

        handleAddress(Collections.singletonList(comment));

        assertEquals(CommentOrigin.ROLE_OWNER, comment.getAuthorRole());
    }

    @Test
    void aiReplyIsNeitherOwnerNorSpouse() {
        Comments reply = stored(CommentOrigin.OWNER_AVATAR, null);
        reply.setIp(CommentAuditStatusCodec.encode(
                CommentOrigin.ai("127.0.0.1"), CommentAuditStatus.AI_REPLIED, null));

        handleAddress(Collections.singletonList(reply));

        assertEquals(CommentOrigin.ROLE_AI, reply.getAuthorRole());
    }

    @Test
    void secondPassOverAlreadyResolvedRecordsKeepsTheBadge() {
        Comments comment = stored(
                "http://p1.music.126.net/NuOeuoJBN-dNVtKEpMU3kw==/109951165566568772.jpg", null);
        comment.setIp(CommentOrigin.owner("116.22.22.76"));

        // 分页查询会先后两次经过 handleAddress，第一次已经把 ip 抹掉。
        handleAddress(Collections.singletonList(comment));
        handleAddress(Collections.singletonList(comment));

        assertEquals(CommentOrigin.ROLE_OWNER, comment.getAuthorRole());
        assertNull(comment.getIp());
    }

    // ---------- helpers ----------

    private void handleAddress(List<Comments> comments) {
        ReflectionTestUtils.invokeMethod(new CommentServiceImpl(), "handleAddress", comments);
    }

    private MockHttpServletRequest request(String qq, String avatar) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("203.0.113.7");
        request.setParameter("blogid", "1");
        request.setParameter("blogUrl", "about");
        request.setParameter("parentId", "-1");
        request.setParameter("content", "hello");
        request.setParameter("nickname", "琪");
        request.setParameter("email", "guest@example.com");
        request.setParameter("avatar", avatar);
        if (qq != null) {
            request.setParameter("qq", qq);
        }
        return request;
    }

    private Comments stored(String avatar, String ip) {
        Comments comment = new Comments();
        comment.setContent("内容");
        comment.setAvatar(avatar);
        comment.setIp(ip);
        return comment;
    }
}
