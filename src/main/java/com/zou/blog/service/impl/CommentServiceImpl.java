package com.zou.blog.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.zou.blog.mapper.custom.CommentsMapper;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.dto.CommentReplyCount;
import com.zou.blog.model.enums.CommentAuditStatus;
import com.zou.blog.service.AiCommentTaskService;
import com.zou.blog.service.CommentService;
import com.zou.blog.service.EmojiService;
import com.zou.blog.service.support.CommentCacheInvalidator;
import com.zou.blog.util.CommentAuditStatusCodec;
import com.zou.blog.util.CommentContentHtml;
import com.zou.blog.util.CommentOrigin;
import lombok.extern.slf4j.Slf4j;
import com.zou.blog.model.dto.DanmakuComment;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import javax.annotation.Resource;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * @author: 邹祥发
 * @date: 2022/7/12 08:10
 */
@Service
@Slf4j
public class CommentServiceImpl extends ServiceImpl<CommentsMapper, Comments> implements CommentService {

    @Resource
    private CommentsMapper commentsMapper;
    @javax.annotation.Resource private com.zou.blog.service.image.ImageUsageIndex imageUsage;
    @Resource
    private EmojiService emojiService;
    @Lazy
    @Resource
    private AiCommentTaskService aiCommentTaskService;
    @Resource
    private CommentCacheInvalidator commentCacheInvalidator;
    @Resource
    private com.zou.blog.email.BlockedCommentNotification blockedCommentNotification;

    /**
     * 评论自己的缓存名。
     *
     * <p>这两个缓存原先挂在 articles 上，与文章正文、归档、侧栏共用同一个
     * maximumSize=512 的 Caffeine 实例。而分页那条的键里含 page 和 size，
     * 都是免鉴权的请求参数——照着 ?size=1..600 刷一遍就能把整个文章缓存挤干净，
     * 之后每个文章页都要重新查库。缓存的内容本来就是评论，归到 comments 更对，
     * 也让这类刷键行为伤不到文章缓存。</p>
     *
     * <p>失效语义不变：CommentCacheInvalidator 本来就同时清 articles 和 comments，
     * 评论一有变动两边都会清。反过来清 articles 的那几处是标签/分类/设置变更，
     * 与评论内容无关，不再连带清评论缓存是正确的。</p>
     */
    private static final String COMMENTS_CACHE_NAME = CommentCacheInvalidator.COMMENTS_CACHE_NAME;
    private static final int MAX_STATUS_UPDATE_ATTEMPTS = 3;

    @Override
    @Transactional(rollbackFor = RuntimeException.class)
    public void save(Comments comments, int parentCommentId) {
        // 评论需审核后可见 - 使用新的审核状态枚举
        comments.setIsVisible(CommentAuditStatus.PENDING.getCode());
        // auditStatus 仅用于当前对象；持久化状态统一编码在兼容字段中。
        comments.setAuditStatus(CommentAuditStatus.PENDING.getDetailCode());
        comments.setIp(CommentAuditStatusCodec.encode(
                comments.getIp(),
                CommentAuditStatus.PENDING,
                null));
        // XSS防护：先进行HTML转义，再处理表情
        String escapedContent = CommentContentHtml.sanitizeSubmission(comments.getContent());
        String safeHtml = convertOnlyEmojis(escapedContent);
        comments.setContent(safeHtml);
        commentsMapper.insert(comments);
        imageUsage.comment(comments.getId());
        commentCacheInvalidator.invalidateAfterCommit();

        // 异步触发AI审核和回复流程
        triggerAiReviewAfterCommit(comments.getId());

        // 邮件通知移到AI审核通过后发送，这里不再发送
        // 所有评论（包括回复）都需要等待AI审核通过后才发送邮件通知
    }

    private void triggerAiReviewAfterCommit(Integer commentId) {
        Runnable trigger = () -> {
            try {
                aiCommentTaskService.asyncProcessComment(commentId);
                log.info("评论已提交，已触发AI审核流程: commentId={}", commentId);
            } catch (Exception e) {
                log.error("触发AI审核流程失败: commentId={}", commentId, e);
            }
        };

        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            trigger.run();
            return;
        }

        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                trigger.run();
            }
        });
    }

    private String convertOnlyEmojis(String content) {
        // 只处理 [:表情名:] 格式的表情
        Pattern pattern = Pattern.compile("\\[:([a-zA-Z0-9_@-]+):\\]");
        Matcher matcher = pattern.matcher(content);
        StringBuffer sb = new StringBuffer();

        while (matcher.find()) {
            String emojiName = matcher.group(1);
            if (isValidEmoji(emojiName)) {
                matcher.appendReplacement(sb,
                        "<img src=\"/static/img/emoji/" + emojiName + ".png\" " +
                                "alt=\"" + emojiName + "\" " +
                                "style=\"display: inline-block; width: 32px; height: 32px; vertical-align: middle; margin: 0 3px;\">");
            } else {
                // 保留无效表情标记
                matcher.appendReplacement(sb, matcher.group(0));
            }
        }
        matcher.appendTail(sb);

        return sb.toString();
    }

    // 验证表情名称是否有效
    private boolean isValidEmoji(String emojiName) {
        return emojiService.isValidEmoji(emojiName);
    }

    @Override
    public Integer findThreadId(Integer commentId) {
        Integer mappedThreadId = commentsMapper.findThreadId(commentId);
        if (mappedThreadId != null) {
            return mappedThreadId;
        }
        Comments comment = commentsMapper.selectById(commentId);
        if (comment == null) {
            return null;
        }
        if (comment.getParentId() == null || comment.getParentId() == -1) {
            return comment.getId();
        }

        Integer currentParentId = comment.getParentId();
        Integer threadId = currentParentId;

        // 防止死循环，设置最大深度
        int maxDepth = 100;
        // 祖先的 parentId 为空同样按顶级处理
        while (currentParentId != null && currentParentId != -1 && maxDepth > 0) {
            threadId = currentParentId;
            Comments parent = commentsMapper.selectById(currentParentId);
            if (parent == null) break;
            currentParentId = parent.getParentId();
            maxDepth--;
        }
        return threadId;
    }

    @Override
    public int getPageNumber(int blogId, int commentId, int pageSize) {
        // 末尾要拿 pageSize 做除数。调用方目前都在控制器里夹过了，但一个会做除法
        // 的服务方法不该指望调用方——pageSize 传 0 就是 ArithmeticException。
        if (pageSize < 1) {
            return 1;
        }
        Comments comment = commentsMapper.selectById(commentId);
        if (comment == null) {
            return 1;
        }

        // Security check: ensure comment belongs to the requested blog
        if (comment.getBlogId() != blogId) {
            return 1;
        }
        List<Integer> visibleStatuses = visibleStatuses();

        // Security check: ensure comment is visible
        if (!visibleStatuses.contains(comment.getIsVisible())) {
            return 1;
        }

        // Find threadId (top-level parent)
        Integer threadId = findThreadId(commentId);

        Comments threadComment = commentsMapper.selectById(threadId);
        if (threadComment == null) return 1;

        // Count comments before this threadId
        // Sort order must match listCommentByBlogIdWithPage: sort ASC, createTime DESC, id ASC.
        LambdaQueryWrapper<Comments> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Comments::getBlogId, blogId)
                .in(Comments::getIsVisible, visibleStatuses)
                .eq(Comments::getParentId, -1);

        Integer targetSort = threadComment.getSort() == null ? 0 : threadComment.getSort();
        java.util.Date targetTime = threadComment.getCreateTime();

        wrapper.and(w -> w
                .lt(Comments::getSort, targetSort)
                .or(i -> i.eq(Comments::getSort, targetSort)
                        .gt(Comments::getCreateTime, targetTime))
                .or(i -> i.eq(Comments::getSort, targetSort)
                        .eq(Comments::getCreateTime, targetTime)
                        .lt(Comments::getId, threadId))
        );

        long count = count(wrapper);

        return (int) (count / pageSize) + 1;
    }

    @Override
    public IPage<Comments> page(Page<Comments> page, LambdaQueryWrapper<Comments> queryWrapper) {
        // 确保使用正确的分页参数
        IPage<Comments> result = baseMapper.selectPage(page, queryWrapper);
        handleAddress(result.getRecords());
        return result;
    }

    @Override
    public IPage<Comments> pageForAdmin(Page<Comments> page, LambdaQueryWrapper<Comments> queryWrapper) {
        IPage<Comments> result = baseMapper.selectPage(page, queryWrapper);
        decodeAuditStatus(result.getRecords());
        handleAddress(result.getRecords());
        return result;
    }

    /**
     * ip 列同时编码了审核细分状态与原因（CommentAuditStatusCodec），必须在 handleAddress 抹掉 ip 之前解出，
     * 否则后台列表里已拒绝/审核失败显示成待审核、AI 回复失败显示成已通过。
     * <p>只给后台用：handleAddress 也服务公开的评论接口（/api/comments/all 等），在那里解出来会把
     * 「敏感内容」「AI审核服务暂时不可用」这类内部原因暴露给所有访客（09-29 曾因此泄露）。</p>
     */
    private static void decodeAuditStatus(List<Comments> comments) {
        if (comments == null) {
            return;
        }
        for (Comments comment : comments) {
            if (comment.getAuditStatus() == null) {
                comment.setAuditStatus(CommentAuditStatusCodec.decode(
                        comment.getIp(), comment.getIsVisible()).getDetailCode());
                comment.setAuditReason(CommentAuditStatusCodec.extractReason(comment.getIp()));
            }
        }
    }

    @Override
    @Cacheable(value = COMMENTS_CACHE_NAME, key = "#blogId")
    public List<Comments> listCommentByBlogId(int blogId) {
        // Fetch ALL visible comments for this blog to calculate reply counts correctly
        // 使用新的审核状态：已通过(1)或已回复(4)的评论可见
        LambdaQueryWrapper<Comments> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Comments::getBlogId, blogId)
                .in(Comments::getIsVisible,
                        CommentAuditStatus.APPROVED.getCode(),
                        CommentAuditStatus.AI_REPLIED.getCode())
                .orderByAsc(Comments::getSort)
                .orderByDesc(Comments::getCreateTime);

        wrapper.select(Comments::getId, Comments::getNickname, Comments::getContent, Comments::getCreateTime, Comments::getAvatar, Comments::getSort, Comments::getParentId, Comments::getProvince, Comments::getParentName, Comments::getIp);

        List<Comments> allComments = list(wrapper);
        handleAddress(allComments);

        // Separate roots and build children map
        List<Comments> roots = new ArrayList<>();
        Map<Integer, List<Comments>> childrenMap = new HashMap<>();

        for (Comments c : allComments) {
            if (c.getParentId() == null || c.getParentId() == -1) {
                roots.add(c);
            } else {
                childrenMap.computeIfAbsent(c.getParentId(), k -> new ArrayList<>()).add(c);
            }
        }

        // Calculate reply counts for roots (including all descendants)
        for (Comments root : roots) {
            long count = countDescendants(root.getId(), childrenMap);
            root.setReplyCount(count);
        }

        return roots;
    }

    /**
     * 护栏上限，不是分页大小。正常数据量（2026-09 实测 426 条）取不满；
     * 真取满了说明该换两段式加载，而不是调大这个数字，详见 Mapper 里的注释。
     */
    private static final int DANMAKU_MAX_ROWS = 2000;

    @Override
    @Cacheable(value = COMMENTS_CACHE_NAME, key = "'danmaku_roots_' + #blogId")
    public List<DanmakuComment> listDanmakuRootComments(int blogId) {
        List<DanmakuComment> comments = commentsMapper.selectVisibleRootCommentsForDanmaku(
                blogId,
                visibleStatuses(),
                DANMAKU_MAX_ROWS);
        for (DanmakuComment comment : comments) {
            comment.setContent(CommentContentHtml.normalizeStoredHtml(comment.getContent()));
        }
        return comments;
    }

    @Override
    @Cacheable(value = COMMENTS_CACHE_NAME, key = "'comment_page_' + #blogId + '_' + #page + '_' + #size")
    public IPage<Comments> listCommentByBlogIdWithPage(int blogId, int page, int size) {
        Page<Comments> pageInfo = new Page<>(page, size);

        // 1. Get Roots (Paginated)
        // 使用新的审核状态：已通过(1)或已回复(4)的评论可见
        LambdaQueryWrapper<Comments> rootWrapper = new LambdaQueryWrapper<>();
        rootWrapper.eq(Comments::getBlogId, blogId)
                .in(Comments::getIsVisible,
                        CommentAuditStatus.APPROVED.getCode(),
                        CommentAuditStatus.AI_REPLIED.getCode())
                .eq(Comments::getParentId, -1)
                .orderByAsc(Comments::getSort)
                .orderByDesc(Comments::getCreateTime)
                .orderByAsc(Comments::getId);

        rootWrapper.select(Comments::getId, Comments::getNickname, Comments::getContent,
                Comments::getCreateTime, Comments::getAvatar, Comments::getSort,
                Comments::getParentId, Comments::getProvince, Comments::getParentName,
                Comments::getIp);

        IPage<Comments> commentsPage = page(pageInfo, rootWrapper);
        List<Comments> roots = commentsPage.getRecords();
        handleAddress(roots);

        // 2. Get All Potential Descendants (Non-roots) to calculate counts
        // Fetching all comments for the blog is usually acceptable for personal blogs.
        // 使用新的审核状态：已通过(1)或已回复(4)的评论可见
        if (roots != null && !roots.isEmpty()) {
            List<Integer> rootIds = roots.stream().map(Comments::getId).collect(Collectors.toList());
            Map<Integer, Long> replyCounts = commentsMapper
                    .countVisibleDescendantsByRoots(blogId, rootIds, visibleStatuses())
                    .stream()
                    .collect(Collectors.toMap(CommentReplyCount::getRootId, CommentReplyCount::getReplyCount));
            for (Comments root : roots) {
                root.setReplyCount(replyCounts.getOrDefault(root.getId(), 0L));
            }
        }

        return commentsPage;
    }

    /**
     * Recursively count descendants
     */
    private long countDescendants(Integer parentId, Map<Integer, List<Comments>> childrenMap) {
        List<Comments> children = childrenMap.get(parentId);
        if (children == null || children.isEmpty()) {
            return 0;
        }
        long count = children.size();
        for (Comments child : children) {
            count += countDescendants(child.getId(), childrenMap);
        }
        return count;
    }

    @Override
    @Transactional(rollbackFor = RuntimeException.class)
    public void removeById(Integer id) {
        removeBatchByIds(id == null ? Collections.emptyList() : Collections.singletonList(id));
    }

    @Override
    public List<Comments> findDescendants(Integer id) {
        if (id == null) {
            return Collections.emptyList();
        }
        List<Comments> descendants = commentsMapper.selectDescendantsForAdmin(id);
        return descendants == null ? Collections.emptyList() : descendants;
    }

    @Override
    public List<Comments> findRepliesBlockingDelete(Collection<Integer> ids) {
        if (ids == null || ids.isEmpty()) {
            return Collections.emptyList();
        }
        Set<Integer> deleting = new LinkedHashSet<>(ids);
        Map<Integer, Comments> blocking = new LinkedHashMap<>();
        for (Integer id : deleting) {
            for (Comments child : findDescendants(id)) {
                // 同一批里已经带上的子孙不算阻塞——那就是"先删子评论"本身。
                if (!deleting.contains(child.getId())) {
                    blocking.put(child.getId(), child);
                }
            }
        }
        return new ArrayList<>(blocking.values());
    }

    @Override
    @Transactional(rollbackFor = RuntimeException.class)
    public void removeBatchByIds(List<Integer> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        // 兜底校验：拒绝制造孤儿回复。控制器会先查一遍好给出可读的提示，
        // 这里再拦一道，任何调用方都绕不过去。
        List<Comments> blocking = findRepliesBlockingDelete(ids);
        if (!blocking.isEmpty()) {
            throw new IllegalStateException(
                    "删除会遗留 " + blocking.size() + " 条孤儿回复，请连同回复一起删除");
        }
        if (commentsMapper.deleteBatchIds(new LinkedHashSet<>(ids)) > 0) {
            new LinkedHashSet<>(ids).forEach(imageUsage::comment);
            commentCacheInvalidator.invalidateAfterCommit();
        }
    }

    @Override
    @Transactional(rollbackFor = RuntimeException.class)
    public boolean updateAuditStatus(Integer commentId,
                                     CommentAuditStatus targetStatus,
                                     String reason) {
        boolean updated = updateAuditStatusInternal(
                commentId,
                targetStatus,
                reason,
                null);
        if (updated) {
            commentCacheInvalidator.invalidateAfterCommit();
            scheduleApprovedReply(commentId);
        }
        return updated;
    }

    private void scheduleApprovedReply(Integer id) {
        Comments saved=commentsMapper.selectById(id);
        if(saved!=null&&CommentAuditStatusCodec.decode(saved.getIp(),saved.getIsVisible())==CommentAuditStatus.AI_REPLY_PENDING)triggerAiReviewAfterCommit(id);
    }

    @Override
    @Transactional(rollbackFor = RuntimeException.class)
    public int updateAuditStatus(List<Integer> commentIds,
                                 CommentAuditStatus targetStatus,
                                 String reason) {
        if (commentIds == null || commentIds.isEmpty()) {
            return 0;
        }

        int updatedCount = 0;
        for (Integer commentId : new LinkedHashSet<>(commentIds)) {
            if (commentId == null
                    || !updateAuditStatusInternal(commentId, targetStatus, reason, null)) {
                throw new IllegalStateException(
                        "Failed to update audit status for comment " + commentId);
            }
            updatedCount++;
            scheduleApprovedReply(commentId);
        }
        if (updatedCount > 0) {
            commentCacheInvalidator.invalidateAfterCommit();
        }
        return updatedCount;
    }

    @Override
    @Transactional(rollbackFor = RuntimeException.class)
    public boolean transitionAuditStatus(Integer commentId,
                                         CommentAuditStatus targetStatus,
                                         String reason,
                                         CommentAuditStatus... expectedStatuses) {
        if (expectedStatuses == null || expectedStatuses.length == 0) {
            throw new IllegalArgumentException("expectedStatuses must not be empty");
        }

        boolean updated = updateAuditStatusInternal(
                commentId,
                targetStatus,
                reason,
                new HashSet<>(Arrays.asList(expectedStatuses)));
        if (updated) {
            commentCacheInvalidator.invalidateAfterCommit();
        }
        return updated;
    }

    @Override
    @Transactional(rollbackFor = RuntimeException.class)
    public boolean completeAiReply(Integer originalCommentId, Comments aiReply) {
        if (originalCommentId == null || aiReply == null) {
            return false;
        }

        boolean transitioned = updateAuditStatusInternal(
                originalCommentId,
                CommentAuditStatus.AI_REPLIED,
                null,
                new HashSet<>(Arrays.asList(CommentAuditStatus.AI_REPLYING)));
        if (!transitioned) {
            return false;
        }
        if (commentsMapper.insert(aiReply) <= 0) {
            throw new IllegalStateException("AI reply was not inserted");
        }
        imageUsage.comment(aiReply.getId());

        commentCacheInvalidator.invalidateAfterCommit();
        return true;
    }

    @Override
    @Transactional(rollbackFor = RuntimeException.class)
    public boolean updateSort(Integer commentId, Integer sort) {
        if (commentId == null || commentsMapper.selectById(commentId) == null) {
            return false;
        }

        UpdateWrapper<Comments> wrapper = new UpdateWrapper<>();
        wrapper.eq("id", commentId)
                .set("sort", sort)
                .set("update_time", new Date());
        boolean updated = commentsMapper.update(null, wrapper) > 0;
        if (updated) {
            commentCacheInvalidator.invalidateAfterCommit();
        }
        return updated;
    }

    @Override
    public long commentCount(int id) {
        // 使用新的审核状态：已通过(1)或已回复(4)的评论可见
        return count(new LambdaQueryWrapper<Comments>()
                .eq(Comments::getBlogId, id)
                .eq(Comments::getParentId, -1)
                .in(Comments::getIsVisible,
                        CommentAuditStatus.APPROVED.getCode(),
                        CommentAuditStatus.AI_REPLIED.getCode()));
    }

    @Override
    @Cacheable(value = COMMENTS_CACHE_NAME, key = "'total_comment_count'")
    public long totalCommentCount() {
        // 只统计一级可见留言（不含回复），口径与前台留言区一致
        return count(new LambdaQueryWrapper<Comments>()
                .eq(Comments::getParentId, -1)
                .in(Comments::getIsVisible,
                        CommentAuditStatus.APPROVED.getCode(),
                        CommentAuditStatus.AI_REPLIED.getCode()));
    }

    @Override
    @Cacheable(value = COMMENTS_CACHE_NAME, key = "'reply_tree:' + #parentId")
    public List<Comments> getReplyTreeByParentId(int parentId) {
        // 1. 先获取父评论信息，确定文章ID
        Comments parentComment = commentsMapper.selectById(parentId);
        if (!isPublicCommentThread(parentComment)) {
            return new ArrayList<>();
        }

        List<Comments> allReplies = commentsMapper.selectVisibleReplyTree(parentId, visibleStatuses());
        handleAddress(allReplies);
        // 3. 在内存中构建回复树
        return buildReplyTreeOptimized(allReplies, parentId);
    }

    @Override
    @Transactional(rollbackFor = RuntimeException.class)
    public boolean recoverInterruptedAiReply(Integer commentId, Date processStartedBefore) {
        if (commentId == null || processStartedBefore == null) {
            return false;
        }
        Comments current = commentsMapper.selectById(commentId);
        if (current == null || current.getUpdateTime() == null
                || !current.getUpdateTime().before(processStartedBefore)
                || CommentAuditStatusCodec.decode(current.getIp(), current.getIsVisible()) != CommentAuditStatus.AI_REPLYING) {
            return false;
        }
        // The normal completion path commits state and reply in one transaction. This
        // additional check protects historical/manual inconsistencies from duplicate replies.
        if (commentsMapper.selectCount(new QueryWrapper<Comments>().eq("parent_id", commentId).likeRight("ip", "ai:")) > 0) {
            log.warn("旧AI回复任务已有回复，跳过自动恢复: commentId={}", commentId);
            return false;
        }
        String reason = CommentAuditStatusCodec.extractReason(current.getIp());
        UpdateWrapper<Comments> update = new UpdateWrapper<>();
        update.eq("id", commentId)
                .eq("is_visible", current.getIsVisible())
                .eq("ip", current.getIp())
                .eq("update_time", current.getUpdateTime())
                .lt("update_time", processStartedBefore)
                .set("is_visible", CommentAuditStatusCodec.visibilityForStorage(CommentAuditStatus.AI_REPLY_FAILED))
                .set("ip", CommentAuditStatusCodec.encode(current.getIp(), CommentAuditStatus.AI_REPLY_FAILED,
                        reason == null ? "上次运行中断，等待重新生成回复" : reason))
                .set("update_time", new Date());
        boolean recovered = commentsMapper.update(null, update) > 0;
        if (recovered) {
            commentCacheInvalidator.invalidateAfterCommit();
        }
        return recovered;
    }

    /** A visible reply must not expose a thread hidden by moderation of any ancestor. */
    private boolean isPublicCommentThread(Comments comment) {
        if (comment == null) {
            return false;
        }
        Integer blogId = comment.getBlogId();
        Set<Integer> visited = new HashSet<>();
        for (int depth = 0; comment != null && depth < 100; depth++) {
            if (!Objects.equals(blogId, comment.getBlogId()) || !visited.add(comment.getId())) {
                return false;
            }
            CommentAuditStatus status = CommentAuditStatusCodec.decode(comment.getIp(), comment.getIsVisible());
            if (status != CommentAuditStatus.AI_REPLY_PENDING && status != CommentAuditStatus.APPROVED && status != CommentAuditStatus.AI_REPLYING
                    && status != CommentAuditStatus.AI_REPLIED && status != CommentAuditStatus.AI_REPLY_FAILED) {
                return false;
            }
            Integer parentId = comment.getParentId();
            if (parentId == null || parentId == -1) {
                return true;
            }
            comment = commentsMapper.selectById(parentId);
        }
        return false;
    }

    /**
     * 使用Map优化树构建
     * 将查询次数从O(n²)降低到O(1)
     */
    private List<Comments> buildReplyTreeOptimized(List<Comments> allReplies, int rootParentId) {
        if (allReplies == null || allReplies.isEmpty()) {
            return new ArrayList<>();
        }

        // 按parentId分组，构建子回复映射表
        Map<Integer, List<Comments>> childrenMap = new HashMap<>();
        for (Comments comment : allReplies) {
            if (comment.getParentId() != null && comment.getParentId() != -1) {
                childrenMap.computeIfAbsent(comment.getParentId(), k -> new ArrayList<>()).add(comment);
            }
        }

        // 获取根节点的直接子回复
        List<Comments> rootReplies = childrenMap.getOrDefault(rootParentId, new ArrayList<>());

        // 递归构建子回复树
        for (Comments rootReply : rootReplies) {
            buildChildRepliesOptimized(rootReply, childrenMap);
        }

        return rootReplies;
    }

    /**
     * 递归构建子回复（优化版）
     * 使用Map直接查找子节点，避免遍历整个列表
     */
    private void buildChildRepliesOptimized(Comments parent, Map<Integer, List<Comments>> childrenMap) {
        List<Comments> children = childrenMap.getOrDefault(parent.getId(), new ArrayList<>());
        parent.setReplyComments(children);

        // 递归构建子回复的子回复
        for (Comments child : children) {
            buildChildRepliesOptimized(child, childrenMap);
        }
    }

    private List<Integer> visibleStatuses() {
        return Arrays.asList(
                CommentAuditStatus.APPROVED.getCode(),
                CommentAuditStatus.AI_REPLIED.getCode()
        );
    }

    private boolean updateAuditStatusInternal(Integer commentId,
                                              CommentAuditStatus targetStatus,
                                              String reason,
                                              Set<CommentAuditStatus> expectedStatuses) {
        if (commentId == null || targetStatus == null) {
            return false;
        }

        for (int attempt = 0; attempt < MAX_STATUS_UPDATE_ATTEMPTS; attempt++) {
            Comments current = commentsMapper.selectById(commentId);
            if (current == null) {
                return false;
            }

            CommentAuditStatus currentStatus = CommentAuditStatusCodec.decode(
                    current.getIp(),
                    current.getIsVisible());
            if (expectedStatuses != null && !expectedStatuses.contains(currentStatus)) {
                log.info("跳过过期的评论状态迁移: commentId={}, currentStatus={}, targetStatus={}",
                        commentId, currentStatus, targetStatus);
                return false;
            }

            CommentAuditStatus effectiveTarget=targetStatus;
            if(expectedStatuses==null&&targetStatus==CommentAuditStatus.APPROVED){
                if(currentStatus==CommentAuditStatus.AI_REPLIED||currentStatus==CommentAuditStatus.AI_REPLY_PENDING||currentStatus==CommentAuditStatus.AI_REPLYING)return true;
                Comments parent=current.getParentId()!=null&&current.getParentId()>0?commentsMapper.selectById(current.getParentId()):null;
                if(com.zou.blog.service.impl.aicomment.CommentReplyPolicy.mustReply(current,parent)){
                    Long replies=commentsMapper.selectCount(new QueryWrapper<Comments>().eq("parent_id",commentId).likeRight("ip","ai:"));
                    effectiveTarget=replies!=null&&replies>0?CommentAuditStatus.AI_REPLIED:CommentAuditStatus.AI_REPLY_PENDING;
                }
            }
            UpdateWrapper<Comments> wrapper = new UpdateWrapper<>();
            wrapper.eq("id", commentId);
            {
                if (current.getIsVisible() == null) {
                    wrapper.isNull("is_visible");
                } else {
                    wrapper.eq("is_visible", current.getIsVisible());
                }
                if (current.getIp() == null) {
                    wrapper.isNull("ip");
                } else {
                    wrapper.eq("ip", current.getIp());
                }
            }

            wrapper.set("is_visible", CommentAuditStatusCodec.visibilityForStorage(effectiveTarget))
                    .set("ip", CommentAuditStatusCodec.encode(
                            current.getIp(),
                            effectiveTarget,
                            reason))
                    .set("update_time", new Date());

            if (commentsMapper.update(null, wrapper) > 0) {
                if(effectiveTarget==CommentAuditStatus.REJECTED&&currentStatus!=CommentAuditStatus.REJECTED
                        &&blockedCommentNotification!=null&&!CommentOrigin.isAi(current.getIp())){
                    blockedCommentNotification.enqueue(current,reason);
                }
                return true;
            }
        }

        log.warn("评论状态更新因并发修改失败: commentId={}, targetStatus={}",
                commentId, targetStatus);
        return false;
    }

    private void handleAddress(List<Comments> comments) {
        if (comments == null) {
            return;
        }
        for (Comments comment : comments) {
            comment.setContent(CommentContentHtml.normalizeStoredHtml(comment.getContent()));
            // 同一批记录可能被处理两次（分页查询内部已调用一次），此时 ip 已被抹掉，
            // 只有首次判定的结果是可信的，不能再算一遍。
            if (comment.getAuthorRole() == null) {
                comment.setAuthorRole(CommentOrigin.role(comment.getIp(), comment.getAvatar()));
            }
            comment.setIp(null);
        }
    }

}
