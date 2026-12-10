package com.zou.blog.mapper.custom;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.dto.CommentReplyCount;
import com.zou.blog.model.dto.DanmakuComment;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;
import java.util.List;

/**
 * @author: 邹祥发
 * @date: 2022/7/12 08:11
 */
@Mapper
public interface CommentsMapper extends BaseMapper<Comments> {
    List<CommentReplyCount> countVisibleDescendantsByRoots(@Param("blogId") int blogId,
                                                           @Param("rootIds") List<Integer> rootIds,
                                                           @Param("visibleStatuses") List<Integer> visibleStatuses);

    List<Comments> selectVisibleReplyTree(@Param("rootId") int rootId,
                                          @Param("visibleStatuses") List<Integer> visibleStatuses);

    List<DanmakuComment> selectVisibleRootCommentsForDanmaku(@Param("blogId") int blogId,
                                                             @Param("visibleStatuses") List<Integer> visibleStatuses,
                                                             @Param("maxRows") int maxRows);

    @org.apache.ibatis.annotations.Select("SELECT COUNT(*) FROM article_comments WHERE audit_work_kind=#{kind}")
    long countAuditTasks(@Param("kind") int kind);

    List<Comments> selectAuditTaskCandidates(
            @Param("visibilityCodes") Collection<Integer> visibilityCodes,
            @Param("afterId") Integer afterId,
            @Param("limit") int limit);

    /** 后台：取一条评论的全部子孙（不过滤可见性），按层级+时间排序。 */
    List<Comments> selectDescendantsForAdmin(@Param("rootId") Integer rootId);

    Integer findThreadId(@Param("commentId") Integer commentId);

    List<Comments> selectInterruptedAiReplyCandidates(@Param("before") java.util.Date before,
                                                     @Param("afterId") Integer afterId,
                                                     @Param("limit") int limit);
}
