package com.zou.blog.service.impl.aicomment;

import com.zou.blog.model.domain.Comments;
import com.zou.blog.service.CommentImageDataUrlResolver;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;

import static com.zou.blog.service.impl.aicomment.AiCommentContent.nullToEmpty;

/**
 * 发给模型看的评论图片：只认站内可信来源（表情包、评论上传图），一次最多 4 张（含表情包）。
 * 2026-10-09 从 AiCommentServiceImpl 拆出（逻辑未改）。
 */
public final class CommentImageInputs {

    public static final int MAX_COMMENT_IMAGE_INPUTS = 4;

    private CommentImageInputs() {
    }

    /** 一张图片和它属于哪条评论、谁发的、与当前评论的关系（current / parent / root / ancestor）。 */
    public static final class Input {
        final String url;
        final Integer commentId;
        final String author;
        final String relationship;

        Input(String url, Integer commentId, String author, String relationship) {
            this.url = url;
            this.commentId = commentId;
            this.author = author;
            this.relationship = relationship;
        }

        public String getUrl() {
            return url;
        }

        String buildContextLabel(int index) {
            return String.format(
                    Locale.ROOT,
                    "[上下文图片%d] 所属评论ID=%s，作者=%s，关系=%s。"
                            + "请将图片与该评论绑定理解；无法确认的细节不要猜测，"
                            + "后续追问应继续使用这些图片，不要要求用户重复上传。",
                    index,
                    commentId == null ? "unknown" : commentId,
                    author == null ? "" : author,
                    relationship);
        }
    }

    /** 评论里有没有能送审的图片。 */
    public static boolean containsReviewableImage(String rawContent) {
        return !CommentImageDataUrlResolver
                .extractTrustedImageUrls(rawContent, 1)
                .isEmpty();
    }

    static List<String> extractTrustedImageUrls(String rawContent, int existingImageCount) {
        if (rawContent == null
                || existingImageCount >= MAX_COMMENT_IMAGE_INPUTS) {
            return Collections.emptyList();
        }
        return CommentImageDataUrlResolver.extractTrustedImageUrls(
                rawContent,
                MAX_COMMENT_IMAGE_INPUTS - existingImageCount);
    }

    /** 审核用：只看当前这条评论自己的图。 */
    public static List<Input> forCurrentComment(Comments comment) {
        if (comment == null) {
            return Collections.emptyList();
        }
        List<String> urls = extractTrustedImageUrls(comment.getContent(), 0);
        List<Input> inputs = new ArrayList<>(urls.size());
        for (String url : urls) {
            inputs.add(new Input(
                    url,
                    comment.getId(),
                    nullToEmpty(comment.getNickname()),
                    "current"));
        }
        return inputs;
    }

    /**
     * Collects images from the current reply chain. Selection priority is the
     * current comment first, then the direct parent and newer ancestors. This
     * keeps follow-up questions grounded in earlier screenshots while obeying
     * the provider's four-image limit.
     */
    public static List<Input> forReply(
            Comments currentComment,
            List<CommentThreadContext.Entry> conversation) {
        LinkedHashMap<String, Input> selected = new LinkedHashMap<>();
        addImageInputs(
                selected,
                currentComment == null ? null : currentComment.getContent(),
                currentComment == null ? null : currentComment.getId(),
                currentComment == null
                        ? ""
                        : nullToEmpty(currentComment.getNickname()),
                "current");

        if (conversation != null && !conversation.isEmpty()) {
            CommentThreadContext.Entry directParent = conversation.get(
                    conversation.size() - 1);
            addConversationEntryImages(
                    selected,
                    directParent,
                    "parent");

            CommentThreadContext.Entry root = conversation.get(0);
            if (root != directParent) {
                addConversationEntryImages(selected, root, "root");
            }

            for (int i = conversation.size() - 1;
                 i >= 0 && selected.size() < MAX_COMMENT_IMAGE_INPUTS;
                 i--) {
                CommentThreadContext.Entry entry = conversation.get(i);
                if (entry != directParent && entry != root) {
                    addConversationEntryImages(
                            selected,
                            entry,
                            "ancestor");
                }
            }
        }
        return new ArrayList<>(selected.values());
    }

    private static void addConversationEntryImages(
            LinkedHashMap<String, Input> selected,
            CommentThreadContext.Entry entry,
            String relationship) {
        if (entry == null || selected.size() >= MAX_COMMENT_IMAGE_INPUTS) {
            return;
        }
        for (String imageUrl : entry.imageUrls) {
            if (selected.size() >= MAX_COMMENT_IMAGE_INPUTS) {
                break;
            }
            selected.putIfAbsent(
                    imageUrl,
                    new Input(
                            imageUrl,
                            entry.commentId,
                            entry.author,
                            relationship));
        }
    }

    private static void addImageInputs(
            LinkedHashMap<String, Input> selected,
            String rawContent,
            Integer commentId,
            String author,
            String relationship) {
        List<String> urls = extractTrustedImageUrls(
                rawContent,
                selected.size());
        for (String url : urls) {
            if (selected.size() >= MAX_COMMENT_IMAGE_INPUTS) {
                break;
            }
            selected.putIfAbsent(
                    url,
                    new Input(
                            url,
                            commentId,
                            author,
                            relationship));
        }
    }
}
