package com.zou.blog.service.impl.aicomment;

import com.zou.blog.model.domain.Comments;
import com.zou.blog.util.CommentOrigin;

/**
 * 审核、回复、处理流程判断评论作者是不是博主 / 博主夫人。
 * 2026-10-10 从 AiCommentServiceImpl 拆出（逻辑未改）。
 */
final class CommentAuthorRole {

    private CommentAuthorRole() {
    }

    /**
     * 评论作者身份。全站只有 {@link CommentOrigin#role(String, String)} 一套规则，
     * 这里不再自己比对邮箱或头像，避免同一个问题出现第二种答案。
     */
    static String authorRoleOf(Comments comment) {
        return comment == null
                ? CommentOrigin.ROLE_GUEST
                : CommentOrigin.role(comment.getIp(), comment.getAvatar());
    }

    static boolean isBlogger(Comments comment) {
        return CommentOrigin.ROLE_OWNER.equals(authorRoleOf(comment));
    }

    static boolean isBloggerWife(Comments comment) {
        return CommentOrigin.ROLE_SPOUSE.equals(authorRoleOf(comment));
    }
}
