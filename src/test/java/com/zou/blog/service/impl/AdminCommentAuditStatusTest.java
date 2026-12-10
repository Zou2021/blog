package com.zou.blog.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zou.blog.mapper.custom.CommentsMapper;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.enums.CommentAuditStatus;
import com.zou.blog.util.CommentAuditStatusCodec;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 后台评论列表的审核细分状态。
 *
 * <p>ip 列同时编码「原 IP|原因|细分状态码」。handleAddress 会把 ip 抹掉，后台控制器以前在那之后才解码，
 * 于是拿到 null：已拒绝、审核失败显示成待审核，AI 回复失败显示成已通过，失败原因永远是空的。</p>
 *
 * <p>但 handleAddress 同时服务公开评论接口（/api/comments/all、回复树、评论片段），所以解码只能放在
 * 后台专用的 pageForAdmin 里——09-29 一度放进 handleAddress，公开接口就把「敏感内容」这类内部原因带了出去。</p>
 */
class AdminCommentAuditStatusTest {

    @Test
    void adminPageDecodesStatusAndReasonBeforeTheIpIsCleared() {
        Comments rejected = comment(CommentAuditStatus.REJECTED, "含广告链接");
        Comments auditFailed = comment(CommentAuditStatus.AUDIT_FAILED, "上游超时");
        Comments replyFailed = comment(CommentAuditStatus.AI_REPLY_FAILED, "HTTP 403");
        Comments approved = comment(CommentAuditStatus.APPROVED, null);

        List<Comments> records = adminPage(rejected, auditFailed, replyFailed, approved);

        assertEquals(4, records.size());
        assertEquals(CommentAuditStatus.REJECTED.getDetailCode(), rejected.getAuditStatus());
        assertEquals("含广告链接", rejected.getAuditReason());
        assertEquals(CommentAuditStatus.AUDIT_FAILED.getDetailCode(), auditFailed.getAuditStatus());
        assertEquals("上游超时", auditFailed.getAuditReason());
        assertEquals(CommentAuditStatus.AI_REPLY_FAILED.getDetailCode(), replyFailed.getAuditStatus());
        assertEquals(CommentAuditStatus.APPROVED.getDetailCode(), approved.getAuditStatus());
        // 前台不能拿到 IP
        assertNull(rejected.getIp());
        assertNull(approved.getIp());
    }

    @Test
    void publicAddressHandlingNeverExposesAuditStatusOrReason() {
        // AI 回复失败的评论仍然可见，会出现在公开接口里
        Comments replyFailed = comment(CommentAuditStatus.AI_REPLY_FAILED, "HTTP 403");
        Comments approved = comment(CommentAuditStatus.APPROVED, null);

        ReflectionTestUtils.invokeMethod(new CommentServiceImpl(), "handleAddress",
                Arrays.asList(replyFailed, approved));

        assertNull(replyFailed.getAuditStatus());
        assertNull(replyFailed.getAuditReason());
        assertNull(approved.getAuditStatus());
        assertNull(replyFailed.getIp());
    }

    @SuppressWarnings("unchecked")
    private static List<Comments> adminPage(Comments... comments) {
        CommentServiceImpl service = new CommentServiceImpl();
        CommentsMapper mapper = mock(CommentsMapper.class);
        Page<Comments> page = new Page<>(1, 10);
        page.setRecords(Arrays.asList(comments));
        when(mapper.selectPage(any(), any())).thenReturn(page);
        org.springframework.test.util.ReflectionTestUtils.setField(service, "imageUsage", org.mockito.Mockito.mock(com.zou.blog.service.image.ImageUsageIndex.class));
        ReflectionTestUtils.setField(service, "baseMapper", mapper);

        IPage<Comments> result = service.pageForAdmin(new Page<>(1, 10), new LambdaQueryWrapper<>());
        return result.getRecords();
    }

    private static Comments comment(CommentAuditStatus status, String reason) {
        Comments comment = new Comments();
        // 按落库时的真实可见性构造（AI 回复失败的评论审核已通过，仍然可见）
        comment.setIsVisible(CommentAuditStatusCodec.visibilityForStorage(status));
        comment.setIp(CommentAuditStatusCodec.encode("1.2.3.4", status, reason));
        comment.setContent("正文");
        return comment;
    }
}
