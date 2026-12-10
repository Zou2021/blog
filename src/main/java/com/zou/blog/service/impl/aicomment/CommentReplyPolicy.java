package com.zou.blog.service.impl.aicomment;

import com.zou.blog.model.domain.Comments;
import com.zou.blog.service.ExplicitImageRequest;
import com.zou.blog.util.CommentOrigin;

/** Readers can talk to each other without an unsolicited assistant joining every turn. */
public final class CommentReplyPolicy {
    private CommentReplyPolicy() { }
    public static boolean mustReply(Comments current, Comments parent) {
        if(current==null||CommentOrigin.ROLE_AI.equals(CommentOrigin.role(current.getIp(),current.getAvatar())))return false;
        return current.getParentId()==null||current.getParentId()<=0||parent!=null&&CommentOrigin.ROLE_AI.equals(CommentOrigin.role(parent.getIp(),parent.getAvatar()));
    }
    public static boolean shouldReply(Comments current, Comments parent) {
        if (current == null || parent == null || current.getParentId() == null || current.getParentId() <= 0) return true;
        String text = ExplicitImageRequest.currentText(current.getContent());
        String role = CommentOrigin.role(parent.getIp(), parent.getAvatar());
        return CommentOrigin.ROLE_AI.equals(role) || CommentOrigin.ROLE_OWNER.equals(role)
                || CommentThreadContext.identityKey(current).equals(CommentThreadContext.identityKey(parent))
                || text.matches("(?is).*(?:@?AI(?:小助手)?|小助手|博主|站长|帮忙解答).*" )
                || ExplicitImageRequest.isCandidate(text);
    }
}
