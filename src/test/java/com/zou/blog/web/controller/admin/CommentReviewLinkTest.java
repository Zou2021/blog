package com.zou.blog.web.controller.admin;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.service.CommentService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.ui.ExtendedModelMap;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class CommentReviewLinkTest {
 @Test void emailLinkFiltersExactlyTheBlockedCommentRatherThanSearchingItsIdAsText(){
  TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(),"unit"),Comments.class);
  CommentService service=mock(CommentService.class);when(service.pageForAdmin(any(),any())).thenReturn(new Page<Comments>(1,10));CommentsController controller=new CommentsController();ReflectionTestUtils.setField(controller,"commentService",service);
  assertEquals("admin/admin_comments",controller.viewComments(new ExtendedModelMap(),1,10,null,null,null,742));
  ArgumentCaptor<LambdaQueryWrapper> filter=ArgumentCaptor.forClass(LambdaQueryWrapper.class);verify(service).pageForAdmin(any(),filter.capture());assertTrue(filter.getValue().getSqlSegment().contains("id ="));assertTrue(filter.getValue().getParamNameValuePairs().containsValue(742));
 }
}
