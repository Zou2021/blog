package com.zou.blog.service.impl.aicomment;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.zou.blog.mapper.custom.CommentsMapper;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.enums.CommentAuditStatus;
import com.zou.blog.util.CommentOrigin;
import com.zou.blog.util.EmojiImageUtils;
import com.zou.blog.util.TextUtils;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.UnaryOperator;

import static com.zou.blog.service.impl.aicomment.AiCommentContent.nullToEmpty;

/**
 * AI 回复的对话上下文：当前评论的回复链（楼主 → … → 被回复的那条）和它所在楼层里更早的可见评论。
 * 2026-10-09 从 AiCommentServiceImpl 拆出（逻辑未改）。
 */
@Slf4j
public final class CommentThreadContext {

    /**
     * 回复上下文（2026-10-06 起取整个楼层）：回复链全部保留，同楼其它分支按从新到旧补齐，
     * 合计最多这么多条、这么多字；单条超过 MAX_TURN_CHARS 截断。
     */
    private static final int MAX_FLOOR_CONTEXT_ENTRIES = 30;
    private static final int MAX_FLOOR_CONTEXT_CHARS = 12000;
    private static final int MAX_TURN_CHARS = 800;
    /** 一个楼层最多往下取多少条评论（防止异常数据把整篇文章的评论都拉进来）。 */
    private static final int MAX_FLOOR_FETCH = 300;
    private static final int MAX_CONVERSATION_TRAVERSAL = 50;

    private final CommentsMapper commentsMapper;
    /** 评论 HTML → 给模型看的文字（AiCommentContent.cleanHtmlForAi，带上站内表情清单）。 */
    private final UnaryOperator<String> htmlToText;

    public CommentThreadContext(CommentsMapper commentsMapper, UnaryOperator<String> htmlToText) {
        this.commentsMapper = commentsMapper;
        this.htmlToText = htmlToText;
    }

    /** 上下文里的一条评论。 */
    public static final class Entry {
        /** 在当前评论的回复链上（楼主 → … → 被回复的那条）；同楼其它分支为 false。 */
        final boolean replyPath;
        final Integer commentId;
        final Integer parentId;
        final String author;
        final String content;
        final List<String> imageUrls;
        final int distanceFromCurrent;
        final String identityKey;
        final boolean assistant;

        Entry(
                Integer commentId,
                Integer parentId,
                String author,
                String content,
                List<String> imageUrls,
                int distanceFromCurrent,
                String identityKey,
                boolean assistant,
                boolean replyPath) {
            this.replyPath = replyPath;
            this.commentId = commentId;
            this.parentId = parentId;
            this.author = author;
            this.content = content;
            this.imageUrls = imageUrls == null
                    ? Collections.emptyList()
                    : imageUrls;
            this.distanceFromCurrent = distanceFromCurrent;
            this.identityKey = identityKey;
            this.assistant = assistant;
        }
    }

    /** 同一个人：有邮箱按邮箱认，没有就只认这一条评论（昵称可能重名，不能拿来认人）。 */
    static String identityKey(Comments comment) {
        if (comment == null) {
            return "";
        }
        if (!TextUtils.isBlank(comment.getEmail())) {
            return "email:" + comment.getEmail().trim().toLowerCase(Locale.ROOT);
        }
        return "comment:" + comment.getId();
    }

    /** 回复链：从被回复的那条一路往上到楼主（只取可见的、同一篇文章的），按时间顺序。 */
    public List<Entry> loadReplyChain(Comments currentComment) {
        return loadReplyChain(currentComment, MAX_TURN_CHARS);
    }

    public List<Entry> loadReplyChainForImageIntent(Comments currentComment) {
        return loadReplyChain(currentComment, 4000);
    }

    private List<Entry> loadReplyChain(Comments currentComment, int maxTurnChars) {
        if (currentComment == null || commentsMapper == null) {
            return Collections.emptyList();
        }
        LinkedList<Entry> context = new LinkedList<>();
        Set<Integer> visited = new HashSet<>();
        Integer parentId = currentComment.getParentId();
        while (parentId != null
                && parentId > 0
                && visited.size() < MAX_CONVERSATION_TRAVERSAL
                && visited.add(parentId)) {
            Comments parent = commentsMapper.selectById(parentId);
            if (parent == null) {
                break;
            }
            if (currentComment.getBlogId() != null
                    && !Objects.equals(
                            currentComment.getBlogId(), parent.getBlogId())) {
                log.warn(
                        "评论父链跨文章，停止构建AI上下文: currentId={}, parentId={}",
                        currentComment.getId(),
                        parent.getId());
                break;
            }
            if (CommentAuditStatus.isVisible(parent.getIsVisible())) {
                context.addFirst(toEntry(parent, visited.size(), true, maxTurnChars));
            }
            parentId = parent.getParentId();
        }
        return context;
    }

    /**
     * 当前评论所在楼层里、比它早的全部可见评论（回复链 + 同楼其它读者、其它分支），按时间顺序。
     * 以前只沿父链往上取，同一楼里别人之间的来回一条都看不到（2026-10-06 用户要求多用户、多楼层上下文要完整）。
     */
    public List<Entry> loadFloor(Comments currentComment, List<Entry> replyChain) {
        if (currentComment == null || currentComment.getId() == null || commentsMapper == null) {
            return replyChain;
        }
        Integer rootId;
        try {
            rootId = commentsMapper.findThreadId(currentComment.getId());
        } catch (RuntimeException e) {
            log.warn("查找评论所在楼层失败，只用回复链做上下文: commentId={}, error={}",
                    currentComment.getId(), e.getMessage());
            return replyChain;
        }
        if (rootId == null || rootId.equals(currentComment.getId())) {
            return replyChain;
        }
        Map<Integer, Entry> byId = new LinkedHashMap<>();
        for (Entry entry : replyChain) {
            byId.put(entry.commentId, entry);
        }
        List<Integer> frontier = Collections.singletonList(rootId);
        int fetched = 0;
        for (int depth = 0;
             !frontier.isEmpty() && fetched < MAX_FLOOR_FETCH && depth < MAX_CONVERSATION_TRAVERSAL;
             depth++) {
            QueryWrapper<Comments> wrapper = new QueryWrapper<>();
            wrapper.in("parent_id", frontier);
            if (currentComment.getBlogId() != null) {
                wrapper.eq("blog_id", currentComment.getBlogId());
            }
            List<Comments> children = commentsMapper.selectList(wrapper);
            List<Integer> next = new ArrayList<>();
            for (Comments child : children == null ? Collections.<Comments>emptyList() : children) {
                if (child == null || child.getId() == null || fetched++ >= MAX_FLOOR_FETCH) {
                    continue;
                }
                next.add(child.getId());
                // 比当前评论晚的（含 AI 对它的回复）不算上下文；没审核通过的不给模型看
                if (child.getId() >= currentComment.getId()
                        || byId.containsKey(child.getId())
                        || !CommentAuditStatus.isVisible(child.getIsVisible())) {
                    continue;
                }
                byId.put(child.getId(), toEntry(child, 0, false));
            }
            frontier = next;
        }
        List<Entry> floor = new ArrayList<>(byId.values());
        floor.sort(Comparator.comparing(entry -> entry.commentId));
        return floor;
    }

    /**
     * 回复链与带图的那几条一定保留（链太长时保留楼主和最近的几层）；同楼其它分支从新到旧补，受条数和字数上限约束。
     * 输出仍按时间顺序。
     */
    static List<Entry> select(List<Entry> conversation, List<CommentImageInputs.Input> imageInputs) {
        if (conversation == null || conversation.isEmpty()) {
            return Collections.emptyList();
        }
        Set<Integer> selectedImageCommentIds = new HashSet<>();
        for (CommentImageInputs.Input imageInput : imageInputs) {
            if (imageInput.commentId != null) {
                selectedImageCommentIds.add(imageInput.commentId);
            }
        }
        List<Entry> required = new ArrayList<>();
        List<Entry> optional = new ArrayList<>();
        for (Entry entry : conversation) {
            if (entry.replyPath || selectedImageCommentIds.contains(entry.commentId)) {
                required.add(entry);
            } else {
                optional.add(entry);
            }
        }
        if (required.size() > MAX_FLOOR_CONTEXT_ENTRIES) {
            List<Entry> trimmed = new ArrayList<>();
            trimmed.add(required.get(0));
            trimmed.addAll(required.subList(
                    required.size() - (MAX_FLOOR_CONTEXT_ENTRIES - 1), required.size()));
            required = trimmed;
        }
        Set<Integer> keep = new HashSet<>();
        int chars = 0;
        for (Entry entry : required) {
            keep.add(entry.commentId);
            chars += entry.content.length();
        }
        for (int i = optional.size() - 1; i >= 0; i--) {
            Entry entry = optional.get(i);
            if (keep.size() >= MAX_FLOOR_CONTEXT_ENTRIES
                    || chars + entry.content.length() > MAX_FLOOR_CONTEXT_CHARS) {
                break;
            }
            keep.add(entry.commentId);
            chars += entry.content.length();
        }
        List<Entry> selected = new ArrayList<>();
        for (Entry entry : conversation) {
            if (keep.contains(entry.commentId)) {
                selected.add(entry);
            }
        }
        return selected;
    }

    private Entry toEntry(Comments comment, int distanceFromCurrent, boolean replyPath) {
        return toEntry(comment, distanceFromCurrent, replyPath, MAX_TURN_CHARS);
    }

    private Entry toEntry(Comments comment, int distanceFromCurrent, boolean replyPath, int maxTurnChars) {
        String content = htmlToText.apply(
                EmojiImageUtils.replaceEmojisWithDescription(
                        comment.getContent()));
        if (content.length() > maxTurnChars) {
            content = content.substring(0, maxTurnChars) + "……";
        }
        boolean assistant = CommentOrigin.isAi(comment.getIp());
        if (assistant) content = content.replace("以上回复由AI自动生成", "").trim();
        // 图片只跟回复链走（当前评论、被回复的、楼主……），其它分支的图不送
        List<String> imageUrls = !replyPath
                ? Collections.emptyList()
                : CommentImageInputs.extractTrustedImageUrls(comment.getContent(), 0);
        return new Entry(
                comment.getId(),
                comment.getParentId(),
                nullToEmpty(comment.getNickname()),
                content,
                imageUrls,
                distanceFromCurrent,
                identityKey(comment),
                assistant,
                replyPath);
    }
}
