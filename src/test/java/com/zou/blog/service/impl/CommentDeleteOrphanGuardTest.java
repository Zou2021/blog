package com.zou.blog.service.impl;

import com.zou.blog.mapper.custom.CommentsMapper;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.service.support.CommentCacheInvalidator;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 后台删除评论不得制造孤儿回复。
 *
 * <p>历史上删父不删子留下过 29 条孤儿回复，跨 5 层嵌套，在前台既展不开也定位
 * 不到，只能靠 SQL 反查才发现。这里锁住服务层的兜底校验。</p>
 */
class CommentDeleteOrphanGuardTest {

    private final CommentsMapper mapper = mock(CommentsMapper.class);
    private final CommentServiceImpl service = new CommentServiceImpl();

    CommentDeleteOrphanGuardTest() {
        org.springframework.test.util.ReflectionTestUtils.setField(service, "imageUsage", org.mockito.Mockito.mock(com.zou.blog.service.image.ImageUsageIndex.class));
        ReflectionTestUtils.setField(service, "commentsMapper", mapper);
        ReflectionTestUtils.setField(service, "commentCacheInvalidator",
                mock(CommentCacheInvalidator.class));
    }

    private static Comments reply(int id, int parentId) {
        Comments c = new Comments();
        c.setId(id);
        c.setParentId(parentId);
        return c;
    }

    @Test
    void refusesToDeleteACommentThatStillHasReplies() {
        when(mapper.selectDescendantsForAdmin(10))
                .thenReturn(Arrays.asList(reply(11, 10), reply(12, 11)));

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> service.removeBatchByIds(Collections.singletonList(10)));

        assertTrue(error.getMessage().contains("2"), "提示里应写明会遗留几条：" + error.getMessage());
        verify(mapper, never()).deleteBatchIds(any());
    }

    @Test
    void allowsDeletingTheWholeSubtreeInOneBatch() {
        when(mapper.selectDescendantsForAdmin(10))
                .thenReturn(Arrays.asList(reply(11, 10), reply(12, 11)));
        when(mapper.selectDescendantsForAdmin(11)).thenReturn(Collections.singletonList(reply(12, 11)));
        when(mapper.selectDescendantsForAdmin(12)).thenReturn(Collections.emptyList());
        when(mapper.deleteBatchIds(any())).thenReturn(3);

        // 同一批里带上了全部子孙，就是"先删子评论"本身，不该被拦
        service.removeBatchByIds(new ArrayList<>(Arrays.asList(12, 11, 10)));

        verify(mapper).deleteBatchIds(any());
    }

    @Test
    void leafCommentsDeleteWithoutFriction() {
        when(mapper.selectDescendantsForAdmin(anyInt())).thenReturn(Collections.emptyList());
        when(mapper.deleteBatchIds(any())).thenReturn(1);

        service.removeBatchByIds(Collections.singletonList(99));

        verify(mapper).deleteBatchIds(any());
    }

    @Test
    void blockingListNamesOnlyTheRepliesLeftBehind() {
        when(mapper.selectDescendantsForAdmin(10))
                .thenReturn(Arrays.asList(reply(11, 10), reply(12, 11)));
        when(mapper.selectDescendantsForAdmin(11)).thenReturn(Collections.singletonList(reply(12, 11)));

        List<Comments> blocking = service.findRepliesBlockingDelete(Arrays.asList(10, 11));

        assertEquals(1, blocking.size(), "11 已在删除批次里，只剩 12 会被孤立");
        assertEquals(12, blocking.get(0).getId().intValue());
    }
}
