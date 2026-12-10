package com.zou.blog.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.dto.DanmakuComment;
import com.zou.blog.model.enums.CommentAuditStatus;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;

/**
 * @author: 邹祥发
 * @date: 2022/7/12 08:08
 */
public interface CommentService {
    /**
     * 添加评论
     *
     * @param comments
     */
    @Transactional(rollbackFor = RuntimeException.class)
    void save(Comments comments, int parentCommentId);

    /**
     * 评论列表
     *
     * @param blogId
     * @return
     */
    List<Comments> listCommentByBlogId(int blogId);

    /**
     * 弹幕墙候选池：一次返回全部一级可见留言，不做抽样。
     *
     * <p>随机交给前端洗牌，服务端只负责把池子给全——这样单次访问能刷到所有
     * 留言，而不是被钉在服务端抽中的那几十条里循环。</p>
     */
    List<DanmakuComment> listDanmakuRootComments(int blogId);

    /**
     * 分页查询-留言列表
     *
     * @param blogId
     * @param page
     * @param size
     * @return
     */
    IPage<Comments> listCommentByBlogIdWithPage(int blogId, int page, int size);

    /**
     * 评论列表，带分页和筛选
     *
     * @param page         分页对象
     * @param queryWrapper 查询条件
     * @return 分页结果
     */
    IPage<Comments> page(Page<Comments> page, LambdaQueryWrapper<Comments> queryWrapper);

    /** 后台评论列表：在抹掉 ip 之前解出审核细分状态与原因。公开接口不要用。 */
    IPage<Comments> pageForAdmin(Page<Comments> page, LambdaQueryWrapper<Comments> queryWrapper);

    /**
     * 删除评论
     *
     * @param id
     */
    @Transactional(rollbackFor = RuntimeException.class)
    /**
     * 后台：查一条评论下的全部回复（含被屏蔽的），按层级+时间排序。
     */
    List<Comments> findDescendants(Integer id);

    /**
     * 删除前置校验：返回这批 id 删掉后会被孤立的回复。
     *
     * <p>空集合表示可以安全删除。删父不删子正是历史上 29 条孤儿回复的成因，
     * 它们在前台既展不开也定位不到。</p>
     */
    List<Comments> findRepliesBlockingDelete(Collection<Integer> ids);

    void removeById(Integer id);

    /**
     * 根据ID批量删除评论
     *
     * @param ids
     */
    @Transactional(rollbackFor = RuntimeException.class)
    void removeBatchByIds(List<Integer> ids);

    /**
     * 人工设置单条评论的审核状态。
     *
     * @return 评论存在且更新成功时返回 true
     */
    @Transactional(rollbackFor = RuntimeException.class)
    boolean updateAuditStatus(Integer commentId,
                              CommentAuditStatus targetStatus,
                              String reason);

    /**
     * 人工批量设置评论审核状态。
     *
     * @return 实际更新的评论数量
     */
    @Transactional(rollbackFor = RuntimeException.class)
    int updateAuditStatus(List<Integer> commentIds,
                          CommentAuditStatus targetStatus,
                          String reason);

    /**
     * 按预期旧状态执行审核状态迁移，防止迟到的 AI 结果覆盖人工审核。
     */
    @Transactional(rollbackFor = RuntimeException.class)
    boolean transitionAuditStatus(Integer commentId,
                                  CommentAuditStatus targetStatus,
                                  String reason,
                                  CommentAuditStatus... expectedStatuses);

    /**
     * 仅在父评论仍处于AI回复中时，原子地完成状态迁移并插入AI回复。
     */
    @Transactional(rollbackFor = RuntimeException.class)
    boolean completeAiReply(Integer originalCommentId, Comments aiReply);

    /** Recover only a previous process's interrupted reply; never starts AI or email work. */
    @Transactional(rollbackFor = RuntimeException.class)
    boolean recoverInterruptedAiReply(Integer commentId, java.util.Date processStartedBefore);

    /**
     * 更新评论排序并同步失效评论缓存。
     */
    @Transactional(rollbackFor = RuntimeException.class)
    boolean updateSort(Integer commentId, Integer sort);

    long commentCount(int id);

    /**
     * 全站一级可见留言总数（不含回复），用于首页统计展示。
     */
    long totalCommentCount();

    List<Comments> getReplyTreeByParentId(int parentId);

    /**
     * 计算评论所在的页码
     *
     * @param blogId
     * @param commentId
     * @param pageSize
     * @return
     */
    int getPageNumber(int blogId, int commentId, int pageSize);

    /**
     * 查找评论所属的顶级评论ID（Thread ID）
     *
     * @param commentId
     * @return
     */
    Integer findThreadId(Integer commentId);
}
