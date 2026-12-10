package com.zou.blog.service.impl.aicomment;

import com.zou.blog.mapper.custom.CommentsMapper;
import com.zou.blog.model.domain.Comments;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Multiple edits and branch returns must follow parent relationships, not newest/first image. */
class CommentImageLineageTest {
    private static final String CDN="https://media.example.com/img/";
    private Comments row(int id,int parent,String text,boolean ai) {
        Comments c=new Comments();c.setId(id);c.setParentId(parent);c.setBlogId(1);
        c.setContent(text);c.setIsVisible(1);c.setIp(ai?"ai:127.0.0.1||3":"guest:127.0.0.1||3");
        c.setNickname(ai?"AI小助手":"读者");return c;
    }
    private Map<Integer,Comments> fixture() {
        Map<Integer,Comments> rows=new HashMap<>();
        rows.put(1,row(1,-1,"修改上传图片<img src=\""+CDN+"initial.png\">",false));
        rows.put(2,row(2,1,"第一轮<img src=\""+CDN+"round-one.png\">",true));
        rows.put(3,row(3,2,"把左边改黄",false));
        rows.put(4,row(4,3,"第二轮<img src=\""+CDN+"round-two.png\">",true));
        rows.put(5,row(5,4,"把右边改橙",false));
        rows.put(6,row(6,5,"第三轮<img src=\""+CDN+"round-three.png\">",true));
        rows.put(90,row(90,2,"另一个旁支<img src=\""+CDN+"unrelated.png\">",true));
        return rows;
    }
    private void assertSource(int parent,String expected) {
        Map<Integer,Comments> rows=fixture();CommentsMapper mapper=mock(CommentsMapper.class);
        when(mapper.selectById(anyInt())).thenAnswer(i->rows.get(i.getArgument(0)));
        Comments current=row(100,parent,"保留其余内容，继续修改这张图",false);
        CommentThreadContext thread=new CommentThreadContext(mapper,s->s);
        List<CommentThreadContext.Entry> chain=thread.loadReplyChain(current);
        CommentImageRequestContext result=CommentImageRequestContext.resolve(current,chain);
        assertNotNull(result);assertEquals(Collections.singletonList(CDN+expected),result.getImageUrls());
        verify(mapper,never()).selectById(90);
        assertTrue(chain.stream().allMatch(e->e.replyPath));
    }
    @Test void consecutiveSecondEditUsesRoundOne(){assertSource(2,"round-one.png");}
    @Test void consecutiveThirdEditUsesRoundTwo(){assertSource(4,"round-two.png");}
    @Test void consecutiveFourthEditUsesRoundThree(){assertSource(6,"round-three.png");}
    @Test void returningToEarlierImageAfterNewerEditsUsesThatImage() {
        Map<Integer,Comments> rows=fixture();CommentsMapper mapper=mock(CommentsMapper.class);
        when(mapper.selectById(anyInt())).thenAnswer(i->rows.get(i.getArgument(0)));
        when(mapper.findThreadId(100)).thenReturn(1);
        when(mapper.selectList(any())).thenReturn(new ArrayList<>(rows.values()),Collections.emptyList());
        Comments current=row(100,2,"修改第一轮图片",false);
        CommentThreadContext thread=new CommentThreadContext(mapper,s->s);
        List<CommentThreadContext.Entry> floor=thread.loadFloor(current,thread.loadReplyChain(current));
        assertTrue(floor.stream().anyMatch(e->e.commentId==6&&!e.replyPath));
        assertTrue(floor.stream().anyMatch(e->e.commentId==90&&!e.replyPath));
        assertEquals(Collections.singletonList(CDN+"round-one.png"),CommentImageRequestContext.resolve(current,floor).getImageUrls());
    }
    @Test void textOnlyContinuationUsesNearestImageOnItsOwnBranch(){assertSource(5,"round-two.png");}
    @Test void mixedFloorContextCannotReplaceImageWithNewerSibling() {
        Comments current=row(100,2,"把左边改成星形",false);
        CommentThreadContext.Entry first=new CommentThreadContext.Entry(2,1,"AI","第一轮",Collections.singletonList(CDN+"round-one.png"),1,"ai",true,true);
        CommentThreadContext.Entry sibling=new CommentThreadContext.Entry(90,2,"AI","旁支",Collections.singletonList(CDN+"unrelated.png"),0,"ai",true,false);
        assertEquals(first.imageUrls,CommentImageRequestContext.resolve(current,Arrays.asList(first,sibling)).getImageUrls());
    }
}
