package com.zou.blog.service.impl;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * AI 审核失败与人工审核的通知契约。
 *
 * <p>AI 审核重试耗尽仍失败时，此前只更新状态、谁都不通知：博主不知道有评论待处理，
 * 作者也永远等不到结论。现在失败提醒博主，博主手动通过后再补发给作者。</p>
 */
class AuditFailureNotificationContractTest {

    private static final String SERVICE =
            "src/main/java/com/zou/blog/service/impl/AiCommentServiceImpl.java";
    private static final String WORKFLOW =
            "src/main/java/com/zou/blog/service/impl/aicomment/AiCommentWorkflow.java";
    private static final String NOTIFIER =
            "src/main/java/com/zou/blog/service/impl/aicomment/AiCommentNotifier.java";
    private static final String ADMIN =
            "src/main/java/com/zou/blog/web/controller/admin/CommentsController.java";
    private static final String STATUS =
            "src/main/java/com/zou/blog/web/controller/front/CommentStatusController.java";
    private static final String IMAGE =
            "src/main/java/com/zou/blog/service/CommentImageDataUrlResolver.java";

    @Test
    void aiFailuresKeepTheirDedicatedAlertAndBlockedCommentsHaveTheirOwnPath() throws IOException {
        String s = read(WORKFLOW);
        assertTrue(s.contains("if (failedStatus == CommentAuditStatus.AUDIT_FAILED) {"),
                "AI 自身失败继续使用专用提醒，屏蔽提醒由持久层统一建单");
        assertTrue(s.contains("sendAuditFailedEmailToBlogger(comment, auditResult.getRejectReason())"),
                "失败时应发提醒");
        assertTrue(read(NOTIFIER).contains("BLOGGER_AUDIT_FAILED"), "应使用专用的通知类型");
    }

    @Test
    void manualApprovalBackfillsTheSubmitterNotification() throws IOException {
        String admin = read(ADMIN);
        assertTrue(admin.contains("aiCommentService.notifySubmitterAfterManualApproval(id)"),
                "单条人工通过后应补发通知");
        assertTrue(admin.contains("ids.forEach(aiCommentService::notifySubmitterAfterManualApproval)"),
                "批量人工通过后也应补发");

        String service = read(SERVICE);
        assertTrue(service.contains("CommentOrigin.ROLE_OWNER.equals(role)"),
                "博主自己的评论不该给自己发通知");
    }

    @Test
    void pollingStopsForBloggerCommentsWithoutLogin() throws IOException {
        String s = read(STATUS);
        // 留言只填 QQ、昵称、内容，博主从不登录，只认 owner: 前缀会让前端一直转圈
        assertTrue(s.contains("CommentOrigin.role(comment.getIp(), comment.getAvatar())"),
                "needAiReply 应走统一身份判定");
        assertFalse(s.contains("CommentOrigin.isOwner(comment.getIp())"),
                "不应再只看 owner: 前缀");
    }

    @Test
    void imageDownloadSendsRefererForHotlinkProtection() throws IOException {
        String s = read(IMAGE);
        // 图床开了 Referer 防盗链，缺这一行会让带图评论的 AI 回复永久失败并被反复重试
        assertTrue(s.contains("setRequestProperty(\"Referer\", DOWNLOAD_REFERER)"),
                "下载图床图片必须带 Referer");
        assertTrue(s.contains("http://localhost:8091/"), "Referer 应为本站");
    }

    private static String read(String path) throws IOException {
        Path file = Paths.get(path);
        if (!Files.exists(file)) {
            file = Paths.get("blog").resolve(path);
        }
        return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    }
}
