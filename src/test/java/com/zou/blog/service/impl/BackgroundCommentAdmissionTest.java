package com.zou.blog.service.impl;
import com.zou.blog.service.AiCommentService;
import com.zou.blog.mapper.custom.CommentsMapper;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class BackgroundCommentAdmissionTest {
 @Test void submissionReturnsBeforeSlowWorkAndQueuedDuplicatesAreCoalesced(){
  AiCommentTaskServiceImpl service=new AiCommentTaskServiceImpl();AiCommentService ai=mock(AiCommentService.class);List<Runnable> queue=new ArrayList<>();ReflectionTestUtils.setField(service,"aiCommentService",ai);ReflectionTestUtils.setField(service,"batchTaskExecutor",(Executor)queue::add);
  service.asyncProcessComments(Arrays.asList(7,7,null,8));service.asyncProcessComments(Collections.singletonList(7));assertEquals(2,queue.size());verifyNoInteractions(ai);
  queue.get(0).run();verify(ai).processComment(7);service.asyncProcessComments(Collections.singletonList(7));assertEquals(3,queue.size());
 }
 @Test void rejectedQueueDoesNotConsumeOrAlterThePersistentComment(){
  AiCommentTaskServiceImpl service=new AiCommentTaskServiceImpl();AiCommentService ai=mock(AiCommentService.class);CommentsMapper mapper=mock(CommentsMapper.class);ReflectionTestUtils.setField(service,"aiCommentService",ai);ReflectionTestUtils.setField(service,"commentsMapper",mapper);ReflectionTestUtils.setField(service,"batchTaskExecutor",(Executor)task->{throw new RejectedExecutionException();});
  assertDoesNotThrow(()->service.asyncProcessComments(Collections.singletonList(7)));verifyNoInteractions(ai,mapper);
  List<Runnable> queue=new ArrayList<>();ReflectionTestUtils.setField(service,"batchTaskExecutor",(Executor)queue::add);service.asyncProcessComments(Collections.singletonList(7));assertEquals(1,queue.size());
 }
}
