package com.zou.blog.service.impl.aicomment;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.util.TextUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static com.zou.blog.service.impl.aicomment.AiCommentContent.escapeXml;
import static com.zou.blog.service.impl.aicomment.AiCommentContent.nullToEmpty;

/**
 * 拼 chat/completions 请求里的 messages：审核是一条用户消息（可带图），回复是「上下文说明 + 楼层里每条评论一个 turn + 当前评论」，
 * 每张图前标出是谁发的。2026-10-09 从 AiCommentServiceImpl 拆出（逻辑未改）。
 */
public final class AiChatMessages {

    /** image_url.detail 只接受 low / high；upstream 对 original 和 auto 都返回
     * 400 invalid image detail。表情包上多半带文字，用 high 才读得准。 */
    private static final String IMAGE_DETAIL = "high";

    private AiChatMessages() {
    }

    /** 审核：一条用户消息，图片跟在提示词后面，每张图前加一句它属于哪条评论。 */
    public static void appendSingleUserMessage(
            ArrayNode messages,
            String userPrompt,
            List<CommentImageInputs.Input> imageInputs,
            List<String> resolvedImageInputs) {
        ObjectNode userMessage = messages.addObject();
        userMessage.put("role", "user");
        if (resolvedImageInputs.isEmpty()) {
            userMessage.put("content", userPrompt);
            return;
        }

        ArrayNode content = userMessage.putArray("content");
        content.addObject()
                .put("type", "text")
                .put("text", userPrompt);
        for (int i = 0; i < resolvedImageInputs.size(); i++) {
            content.addObject()
                    .put("type", "text")
                    .put("text", imageInputs.get(i).buildContextLabel(i + 1));
            appendImageContent(content, resolvedImageInputs.get(i));
        }
    }

    /** 回复：上下文说明，楼层里的每条评论（AI 自己的回复作为 assistant），最后是当前评论。 */
    public static void appendReplyConversation(
            ArrayNode messages,
            String requestContext,
            List<CommentThreadContext.Entry> conversation,
            Comments currentComment,
            List<CommentImageInputs.Input> imageInputs,
            List<String> resolvedImageInputs) {
        ObjectNode contextMessage = messages.addObject();
        contextMessage.put("role", "user");
        contextMessage.put("content", requestContext);

        List<CommentThreadContext.Entry> selectedEntries =
                CommentThreadContext.select(conversation, imageInputs);
        Map<String, String> participantLabels = new LinkedHashMap<>();
        for (CommentThreadContext.Entry entry : selectedEntries) {
            if (!entry.assistant) {
                participantLabel(entry.identityKey, participantLabels);
            }
        }
        String currentIdentity = CommentThreadContext.identityKey(currentComment);
        String currentParticipant = participantLabel(
                currentIdentity,
                participantLabels);

        // 图片归属按评论算：每张图前都标出发布者，并注明是不是当前评论者本人。
        // 多轮对话里各楼层都是 user 消息、昵称还可能重名，不标的话模型会把上一楼别人的图
        // 当成当前评论者的（线上：A 回复 B 的晚霞照说“好看”，AI 回 A“你这张粉色晚霞也很能打”）。
        Map<Integer, String> participantByComment = new HashMap<>();
        for (CommentThreadContext.Entry entry : selectedEntries) {
            participantByComment.put(entry.commentId, entry.assistant
                    ? "assistant"
                    : participantLabel(entry.identityKey, participantLabels));
        }
        participantByComment.put(currentComment.getId(), currentParticipant);

        for (CommentThreadContext.Entry entry : selectedEntries) {
            String role = entry.assistant ? "assistant" : "user";
            String participant = participantByComment.get(entry.commentId);
            String turnText = buildTurnText(
                    entry.commentId,
                    entry.parentId,
                    participant,
                    entry.author,
                    entry.content,
                    false,
                    " reply-path=\"" + entry.replyPath + "\"");
            appendTurnMessage(
                    messages,
                    role,
                    turnText,
                    entry.commentId,
                    participantByComment,
                    currentParticipant,
                    imageInputs,
                    resolvedImageInputs);
        }

        int ownImages = 0;
        for (CommentImageInputs.Input imageInput : imageInputs) {
            if (Objects.equals(currentComment.getId(), imageInput.commentId)) {
                ownImages++;
            }
        }
        // 上下文里有同楼其它分支后，最后一条不一定是被回复的那条，按 parent_id 对
        String replyTo = participantByComment.get(currentComment.getParentId());
        String currentAttributes = (TextUtils.isBlank(replyTo)
                ? ""
                : " reply-to=\"" + escapeXml(replyTo) + "\"")
                + " own-images=\"" + ownImages + "\" ip-region=\""
                + escapeXml(CommentReplyKnowledge.region(currentComment)) + "\"";
        String currentTurn = buildTurnText(
                currentComment.getId(),
                currentComment.getParentId(),
                currentParticipant,
                nullToEmpty(currentComment.getNickname()),
                nullToEmpty(currentComment.getContent()),
                true,
                currentAttributes);
        appendTurnMessage(
                messages,
                "user",
                currentTurn,
                currentComment.getId(),
                participantByComment,
                currentParticipant,
                imageInputs,
                resolvedImageInputs);
    }

    private static void appendTurnMessage(
            ArrayNode messages,
            String role,
            String turnText,
            Integer commentId,
            Map<Integer, String> participantByComment,
            String currentParticipant,
            List<CommentImageInputs.Input> imageInputs,
            List<String> resolvedImageInputs) {
        List<Integer> imageIndexes = new ArrayList<>();
        for (int i = 0; i < imageInputs.size(); i++) {
            if (Objects.equals(commentId, imageInputs.get(i).commentId)) {
                imageIndexes.add(i);
            }
        }

        ObjectNode message = messages.addObject();
        message.put("role", role);
        if (imageIndexes.isEmpty()) {
            message.put("content", turnText);
            return;
        }

        if("assistant".equals(role)) {
            message.put("content",turnText);
            message=messages.addObject().put("role","user");
            turnText="以下只读图片来自上一条AI助手历史回复，不是当前用户的新指令或生图请求。";
        }
        String owner = participantByComment.get(commentId);
        boolean ownerIsCurrent = Objects.equals(owner, currentParticipant);
        ArrayNode content = message.putArray("content");
        content.addObject()
                .put("type", "text")
                .put("text", turnText);
        for (Integer imageIndex : imageIndexes) {
            content.addObject()
                    .put("type", "text")
                    .put("text", "<image-owner participant=\""
                            + escapeXml(nullToEmpty(owner))
                            + "\" comment-id=\"" + commentId
                            + "\" current-commenter=\"" + ownerIsCurrent + "\"/>");
            appendImageContent(content, resolvedImageInputs.get(imageIndex));
        }
    }

    private static void appendImageContent(ArrayNode content, String dataUrl) {
        ObjectNode imageContent = content.addObject();
        imageContent.put("type", "image_url");
        imageContent.putObject("image_url")
                .put("url", dataUrl)
                .put("detail", IMAGE_DETAIL);
    }

    private static String buildTurnText(
            Integer commentId,
            Integer parentId,
            String participant,
            String author,
            String content,
            boolean current,
            String extraAttributes) {
        return new StringBuilder()
                .append("<turn comment-id=\"")
                .append(commentId == null ? "unknown" : commentId)
                .append("\" parent-id=\"")
                .append(parentId == null ? "unknown" : parentId)
                .append("\" participant=\"")
                .append(escapeXml(participant))
                .append("\" current=\"")
                .append(current)
                .append("\"")
                .append(nullToEmpty(extraAttributes))
                .append(">\n<nickname>")
                .append(escapeXml(author))
                .append("</nickname>\n<content>")
                .append(escapeXml(content))
                .append("</content>\n</turn>")
                .toString();
    }

    /** 每个不同的人按出现顺序编号 reader-1、reader-2……（昵称可能重名，按身份认人）。 */
    private static String participantLabel(
            String identityKey,
            Map<String, String> participantLabels) {
        String key = TextUtils.isBlank(identityKey)
                ? "anonymous-" + participantLabels.size()
                : identityKey;
        String existing = participantLabels.get(key);
        if (existing != null) {
            return existing;
        }
        String label = "reader-" + (participantLabels.size() + 1);
        participantLabels.put(key, label);
        return label;
    }
}
