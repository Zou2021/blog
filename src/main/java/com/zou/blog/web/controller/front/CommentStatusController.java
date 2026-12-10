package com.zou.blog.web.controller.front;

import com.zou.blog.config.AiCommentProperties;
import com.zou.blog.mapper.custom.CommentsMapper;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.enums.CommentAuditStatus;
import com.zou.blog.service.CommentService;
import com.zou.blog.service.ExplicitImageRequest;
import com.zou.blog.util.CommentAuditStatusCodec;
import com.zou.blog.util.CommentContentHtml;
import com.zou.blog.util.CommentOrigin;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;
import java.util.*;

/**
 * 评论状态查询控制器
 * 用于前端轮询查询评论审核状态和AI回复
 *
 * @author: AI Assistant
 * @date: 2026/03/20
 */
@Slf4j
@RestController
@RequestMapping("/api/comments")
public class CommentStatusController {

    @Resource
    private CommentsMapper commentsMapper;

    @Resource
    private CommentService commentService;

    @Resource
    private AiCommentProperties aiCommentProperties;

    /**
     * 单次可查询的评论ID上限。
     *
     * <p>这是个公开 GET 接口，每个 id 要发两次查询（selectById + findAiReply），
     * 原先对 id 个数没有任何限制，?ids=1,2,...,50000 就是十万次查询。
     * 站内前端只调用 /api/comments/detail/{id}，从不调用本接口，
     * 100 这个上限远高于任何可能的正常用量。</p>
     */
    private static final int MAX_STATUS_QUERY_IDS = 100;

    private static final String DEFAULT_REJECT_REASON = "内容不符合社区规范";
    private static final String AI_SERVICE_UNAVAILABLE_MESSAGE =
            "当前AI服务暂时不可用，请稍后再试。";

    /**
     * 批量查询评论状态
     * 用于前端轮询检查评论审核状态和AI回复
     *
     * @param commentIds 评论ID列表
     * @return 评论状态列表
     */
    @GetMapping("/status")
    public List<CommentStatusVO> getCommentsStatus(@RequestParam("ids") String commentIds) {
        if (commentIds == null || commentIds.trim().isEmpty()) {
            return Collections.emptyList();
        }

        List<CommentStatusVO> result = new ArrayList<>();
        String[] ids = commentIds.split(",");
        if (ids.length > MAX_STATUS_QUERY_IDS) {
            log.warn("评论状态查询的ID数量超限，已截断: 传入={}, 上限={}",
                    ids.length, MAX_STATUS_QUERY_IDS);
            ids = Arrays.copyOf(ids, MAX_STATUS_QUERY_IDS);
        }

        // 原先在循环里逐个 selectById，再对每条查一次 AI 回复，而 isPubliclyVisible
        // 还会沿父链逐级查询——100 个 ID 能放大成几百条 SQL。这里先解析出全部 ID，
        // 用两次批量取数拿齐评论和已通过的子回复，父链查询共用一个请求内缓存。
        // 逐条产出的 VO、结果顺序、以及重复 ID 会重复产出这些行为都保持不变。
        List<Integer> parsedIds = new ArrayList<>();
        for (String idStr : ids) {
            try {
                parsedIds.add(Integer.parseInt(idStr.trim()));
            } catch (NumberFormatException e) {
                log.warn("非法的评论ID: {}", idStr);
            }
        }
        if (parsedIds.isEmpty()) {
            return result;
        }

        Map<Integer, Comments> commentCache = fetchCommentsByIds(parsedIds);
        Map<Integer, List<Comments>> repliesByParent =
                fetchApprovedRepliesByParent(commentCache.keySet());

        for (Integer commentId : parsedIds) {
            Comments comment = commentCache.get(commentId);
            if (comment == null) {
                continue;
            }
            CommentStatusVO vo = new CommentStatusVO();
            vo.setId(comment.getId());

            // 从ip字段解析审核状态，保持与单条详情接口一致
            CommentAuditStatus auditStatus = CommentAuditStatusCodec.decode(
                    comment.getIp(),
                    comment.getIsVisible());
            Integer detailStatus = auditStatus.getDetailCode();
            boolean publiclyVisible = isPubliclyVisible(comment, commentCache);
            if (publiclyVisible) {
                populatePublicCommentFields(vo, comment);
            }

            // 检查是否有AI回复
            if (publiclyVisible) {
                Comments aiReply = findAiReply(commentId, repliesByParent, commentCache);
                if (aiReply != null) {
                    vo.setAiReply(convertToReplyVO(aiReply));
                    vo.setStatus(CommentAuditStatus.AI_REPLIED.getDetailCode());
                    vo.setStatusText("已回复");
                    vo.setNeedAiReply(false);
                } else {
                    setStatusForCommentWithoutAiReply(vo, comment, detailStatus);
                }
            } else {
                setStatusForCommentWithoutAiReply(vo, comment, detailStatus);
                vo.setNeedAiReply(false);
            }

            result.add(vo);
        }

        return result;
    }

    /**
     * 查询单条评论的完整信息（包含AI回复）
     *
     * @param commentId 评论ID
     * @return 评论详情
     */
    @GetMapping("/detail/{commentId}")
    public CommentDetailVO getCommentDetail(@PathVariable("commentId") Integer commentId) {
        Comments comment = commentsMapper.selectById(commentId);
        if (comment == null) {
            return null;
        }

        CommentDetailVO vo = new CommentDetailVO();
        vo.setId(comment.getId());

        // 从ip字段解析审核状态
        CommentAuditStatus auditStatus = CommentAuditStatusCodec.decode(
                comment.getIp(),
                comment.getIsVisible());
        Integer detailStatus = auditStatus.getDetailCode();
        boolean publiclyVisible = isPubliclyVisible(comment);
        if (publiclyVisible) {
            populatePublicCommentFields(vo, comment);
            vo.setBlogId(comment.getBlogId());
        }

        // 查找AI回复
        Comments aiReply = publiclyVisible
                ? findAiReply(commentId)
                : null;
        if (aiReply != null) {
            vo.setAiReply(convertToReplyVO(aiReply));
            // 如果有AI回复，状态设为AI_REPLIED(3)
            vo.setStatus(CommentAuditStatus.AI_REPLIED.getDetailCode());
            vo.setStatusText("已回复");
            vo.setNeedAiReply(false);
        } else {
            // 没有AI回复，使用详细状态码
            setStatusForCommentWithoutAiReply(vo, comment, detailStatus);
            if (!publiclyVisible) {
                vo.setNeedAiReply(false);
            }
        }

        // 查询首节点ID（顶级评论ID）
        if (publiclyVisible) {
            Integer threadId = commentService.findThreadId(commentId);
            vo.setThreadId(threadId);
        }

        // AI 服务错误只向前台返回统一提示，详细诊断原因仅供后台读取。
        if (CommentAuditStatus.AUDIT_FAILED.getDetailCode().equals(detailStatus)
                || CommentAuditStatus.AI_REPLY_FAILED.getDetailCode().equals(detailStatus)) {
            vo.setRejectReason(AI_SERVICE_UNAVAILABLE_MESSAGE);
        } else if (CommentAuditStatus.REJECTED.getDetailCode().equals(detailStatus)) {
            String rejectReason = CommentAuditStatusCodec.extractReason(comment.getIp());
            vo.setRejectReason(rejectReason == null ? DEFAULT_REJECT_REASON : rejectReason);
        }

        return vo;
    }

    /**
     * 设置没有AI回复时的展示状态。
     * 博主本人评论或关闭自动回复时，不需要继续等待AI回复。
     */
    private void setStatusForCommentWithoutAiReply(CommentStatusVO vo, Comments comment, Integer detailStatus) {
        boolean needAiReply = needAiReply(comment, detailStatus);
        Comments parent=comment.getParentId()!=null&&comment.getParentId()>0?commentsMapper.selectById(comment.getParentId()):null;
        if(CommentAuditStatus.AI_REPLY_FAILED.getDetailCode().equals(detailStatus)
                && com.zou.blog.service.impl.aicomment.CommentReplyPolicy.mustReply(comment,parent)
                && !CommentAuditStatusCodec.isHandedOff(comment.getIp())){
            vo.setStatus(CommentAuditStatus.AI_REPLY_PENDING.getDetailCode());vo.setStatusText("后台重试中");vo.setNeedAiReply(true);return;
        }
        if (!needAiReply && CommentAuditStatus.AI_REPLYING.getDetailCode().equals(detailStatus)) {
            vo.setStatus(CommentAuditStatus.APPROVED.getDetailCode());
            vo.setStatusText(CommentAuditStatus.APPROVED.getDesc());
        } else {
            vo.setStatus(detailStatus);
            vo.setStatusText(getStatusTextByDetailCode(detailStatus));
        }
        vo.setNeedAiReply(needAiReply);
    }

    /**
     * 前端是否还需要继续轮询等待AI回复。
     */
    private boolean needAiReply(Comments comment, Integer detailStatus) {
        if(comment!=null){
            Comments parent=comment.getParentId()!=null&&comment.getParentId()>0?commentsMapper.selectById(comment.getParentId()):null;
            if(com.zou.blog.service.impl.aicomment.CommentReplyPolicy.mustReply(comment,parent))return detailStatus!=null&&java.util.Arrays.asList(1,2,5,7).contains(detailStatus);
        }
        if (comment == null || detailStatus == null || !aiCommentProperties.isReplyEnabled()) {
            return false;
        }
        // 身份判定走全站唯一那套 role()。这里原本只认 owner: 前缀，而留言只需
        // QQ、昵称、内容，博主从不登录后台，于是他自己的留言判不出是博主：
        // 后端早就跳过了 AI 回复，前端却一直显示"等待AI回复"并持续轮询到超时。
        if (CommentOrigin.ROLE_OWNER.equals(
                CommentOrigin.role(comment.getIp(), comment.getAvatar()))
                && !ExplicitImageRequest.isCandidate(comment.getContent())) {
            return false;
        }
        Comments parent = comment.getParentId() != null && comment.getParentId() > 0
                ? commentsMapper.selectById(comment.getParentId()) : null;
        if (!com.zou.blog.service.impl.aicomment.CommentReplyPolicy.shouldReply(comment, parent)) return false;
        return CommentAuditStatus.APPROVED.getDetailCode().equals(detailStatus)
                || CommentAuditStatus.AI_REPLYING.getDetailCode().equals(detailStatus);
    }

    private boolean isVisibleAuditStatus(CommentAuditStatus status) {
        return status == CommentAuditStatus.AI_REPLY_PENDING || status == CommentAuditStatus.APPROVED
                || status == CommentAuditStatus.AI_REPLYING
                || status == CommentAuditStatus.AI_REPLIED
                || status == CommentAuditStatus.AI_REPLY_FAILED;
    }

    private boolean isPubliclyVisible(Comments comment) {
        return isPubliclyVisible(comment, new HashMap<Integer, Comments>());
    }

    /**
     * 同上，但父链查询走请求内缓存，避免同一批评论把共同祖先反复查库。
     * 缓存里允许存 null，表示"这个父评论查过且不存在"。
     */
    private boolean isPubliclyVisible(Comments comment, Map<Integer, Comments> cache) {
        Comments current = comment;
        Set<Integer> visitedIds = new HashSet<>();
        int remainingDepth = 100;
        while (current != null && remainingDepth-- > 0) {
            if (current.getId() != null && !visitedIds.add(current.getId())) {
                return false;
            }
            CommentAuditStatus currentStatus = CommentAuditStatusCodec.decode(
                    current.getIp(),
                    current.getIsVisible());
            if (!isVisibleAuditStatus(currentStatus)) {
                return false;
            }

            Integer parentId = current.getParentId();
            if (parentId == null || parentId == -1) {
                return true;
            }
            current = resolveComment(parentId, cache);
        }
        return false;
    }

    private void populatePublicCommentFields(CommentStatusVO vo, Comments comment) {
        vo.setContent(CommentContentHtml.normalizeStoredHtml(comment.getContent()));
        vo.setNickname(comment.getNickname());
        vo.setAvatar(comment.getAvatar());
        vo.setCreateTime(comment.getCreateTime());
        vo.setProvince(comment.getProvince());
        vo.setParentId(comment.getParentId());
        vo.setParentName(comment.getParentName());
    }

    /**
     * 查找评论的AI回复
     */
    private Comments findAiReply(Integer parentCommentId,
                                 Map<Integer, List<Comments>> repliesByParent,
                                 Map<Integer, Comments> cache) {
        List<Comments> replies = repliesByParent.get(parentCommentId);
        if (replies == null) {
            return null;
        }
        // 判定逻辑与单条版本逐行一致，只是候选回复来自批量取数的分组
        for (Comments reply : replies) {
            CommentAuditStatus replyStatus = CommentAuditStatusCodec.decode(
                    reply.getIp(),
                    reply.getIsVisible());
            if (!isVisibleAuditStatus(replyStatus)
                    || !isPubliclyVisible(reply, cache)) {
                continue;
            }
            if (CommentOrigin.isAi(reply.getIp())) {
                return reply;
            }
        }
        return null;
    }

    /** 按 ID 批量取回评论，键为评论 ID。 */
    private Map<Integer, Comments> fetchCommentsByIds(List<Integer> ids) {
        Map<Integer, Comments> byId = new HashMap<>();
        List<Integer> distinct = new ArrayList<>(new LinkedHashSet<>(ids));
        List<Comments> comments = commentsMapper.selectBatchIds(distinct);
        if (comments != null) {
            for (Comments comment : comments) {
                if (comment.getId() != null) {
                    byId.put(comment.getId(), comment);
                }
            }
        }
        return byId;
    }

    /**
     * 一次取回这批评论下所有已通过的子回复，按 parent_id 分组。
     *
     * <p>整体按 create_time 倒序取回，分组时保持遍历顺序，因此每组内的顺序
     * 与原先逐个 parent 查询时的 orderByDesc("create_time") 相同。</p>
     */
    private Map<Integer, List<Comments>> fetchApprovedRepliesByParent(Set<Integer> parentIds) {
        Map<Integer, List<Comments>> byParent = new HashMap<>();
        if (parentIds == null || parentIds.isEmpty()) {
            return byParent;
        }
        com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<Comments> wrapper =
            new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<>();
        wrapper.in("parent_id", parentIds);
        wrapper.eq("is_visible", CommentAuditStatus.APPROVED.getCode());
        wrapper.orderByDesc("create_time");
        List<Comments> replies = commentsMapper.selectList(wrapper);
        if (replies != null) {
            for (Comments reply : replies) {
                Integer parentId = reply.getParentId();
                if (parentId == null) {
                    continue;
                }
                List<Comments> bucket = byParent.get(parentId);
                if (bucket == null) {
                    bucket = new ArrayList<>();
                    byParent.put(parentId, bucket);
                }
                bucket.add(reply);
            }
        }
        return byParent;
    }

    /** 取父评论，命中缓存则不查库；查过即缓存，null 也缓存。 */
    private Comments resolveComment(Integer id, Map<Integer, Comments> cache) {
        if (cache.containsKey(id)) {
            return cache.get(id);
        }
        Comments loaded = commentsMapper.selectById(id);
        cache.put(id, loaded);
        return loaded;
    }

    private Comments findAiReply(Integer parentCommentId) {
        // 查询该评论的子评论中是否有AI回复
        // 使用MyBatis Plus的查询方式
        com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<Comments> wrapper = 
            new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<>();
        wrapper.eq("parent_id", parentCommentId);
        wrapper.eq("is_visible", CommentAuditStatus.APPROVED.getCode());
        wrapper.orderByDesc("create_time");
        
        List<Comments> replies = commentsMapper.selectList(wrapper);
        for (Comments reply : replies) {
            CommentAuditStatus replyStatus = CommentAuditStatusCodec.decode(
                    reply.getIp(),
                    reply.getIsVisible());
            if (!isVisibleAuditStatus(replyStatus)
                    || !isPubliclyVisible(reply)) {
                continue;
            }
            // Only the AI service can persist this origin marker.
            if (CommentOrigin.isAi(reply.getIp())) {
                return reply;
            }
        }
        return null;
    }

    /**
     * 转换评论为ReplyVO
     */
    private CommentReplyVO convertToReplyVO(Comments comment) {
        CommentReplyVO vo = new CommentReplyVO();
        vo.setId(comment.getId());
        vo.setContent(CommentContentHtml.normalizeStoredHtml(comment.getContent()));
        vo.setNickname(comment.getNickname());
        vo.setAvatar(comment.getAvatar());
        vo.setCreateTime(comment.getCreateTime());
        vo.setProvince(comment.getProvince());
        vo.setParentId(comment.getParentId());
        return vo;
    }

    /**
     * 获取状态文本（根据详细状态码detailCode）
     */
    private String getStatusTextByDetailCode(Integer detailCode) {
        if (detailCode == null) return "未知";
        CommentAuditStatus status = CommentAuditStatus.getByDetailCode(detailCode);
        if (status != null) {
            return status.getDesc();
        }
        // 如果没有匹配的枚举，使用默认映射
        switch (detailCode) {
            case 0:
                return "待审核";
            case 1:
                return "已通过";
            case 2:
                return "AI回复中";
            case 3:
                return "已回复";
            case 4:
                return "已拒绝";
            case 5:
                return "AI回复失败";
            case 6:
                return "审核失败";
            default:
                return "未知";
        }
    }

    /**
     * 评论状态VO
     */
    public static class CommentStatusVO {
        private Integer id;
        private Integer status;
        private String statusText;
        private String content;
        private String nickname;
        private String avatar;
        private Date createTime;
        private String province;
        private Integer parentId;
        private String parentName;
        private Boolean needAiReply;
        private CommentReplyVO aiReply;

        // Getters and Setters
        public Integer getId() { return id; }
        public void setId(Integer id) { this.id = id; }
        public Integer getStatus() { return status; }
        public void setStatus(Integer status) { this.status = status; }
        public String getStatusText() { return statusText; }
        public void setStatusText(String statusText) { this.statusText = statusText; }
        public String getContent() { return content; }
        public void setContent(String content) { this.content = content; }
        public String getNickname() { return nickname; }
        public void setNickname(String nickname) { this.nickname = nickname; }
        public String getAvatar() { return avatar; }
        public void setAvatar(String avatar) { this.avatar = avatar; }
        public Date getCreateTime() { return createTime; }
        public void setCreateTime(Date createTime) { this.createTime = createTime; }
        public String getProvince() { return province; }
        public void setProvince(String province) { this.province = province; }
        public Integer getParentId() { return parentId; }
        public void setParentId(Integer parentId) { this.parentId = parentId; }
        public String getParentName() { return parentName; }
        public void setParentName(String parentName) { this.parentName = parentName; }
        public Boolean getNeedAiReply() { return needAiReply; }
        public void setNeedAiReply(Boolean needAiReply) { this.needAiReply = needAiReply; }
        public CommentReplyVO getAiReply() { return aiReply; }
        public void setAiReply(CommentReplyVO aiReply) { this.aiReply = aiReply; }
    }

    /**
     * 评论回复VO
     */
    public static class CommentReplyVO {
        private Integer id;
        private String content;
        private String nickname;
        private String avatar;
        private Date createTime;
        private String province;
        private Integer parentId;

        // Getters and Setters
        public Integer getId() { return id; }
        public void setId(Integer id) { this.id = id; }
        public String getContent() { return content; }
        public void setContent(String content) { this.content = content; }
        public String getNickname() { return nickname; }
        public void setNickname(String nickname) { this.nickname = nickname; }
        public String getAvatar() { return avatar; }
        public void setAvatar(String avatar) { this.avatar = avatar; }
        public Date getCreateTime() { return createTime; }
        public void setCreateTime(Date createTime) { this.createTime = createTime; }
        public String getProvince() { return province; }
        public void setProvince(String province) { this.province = province; }
        public Integer getParentId() { return parentId; }
        public void setParentId(Integer parentId) { this.parentId = parentId; }
    }

    /**
     * 评论详情VO
     */
    public static class CommentDetailVO extends CommentStatusVO {
        private Integer blogId;
        private Integer threadId;
        private String rejectReason;

        public Integer getBlogId() { return blogId; }
        public void setBlogId(Integer blogId) { this.blogId = blogId; }
        public Integer getThreadId() { return threadId; }
        public void setThreadId(Integer threadId) { this.threadId = threadId; }
        public String getRejectReason() { return rejectReason; }
        public void setRejectReason(String rejectReason) { this.rejectReason = rejectReason; }
    }
}
