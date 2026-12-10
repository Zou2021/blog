package com.zou.blog.web.controller.front;

import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;

/** Public anti-abuse failures retain their HTTP status and a safe, actionable message. */
@RestControllerAdvice(assignableTypes = {ArticleAiChatController.class, FrontCommentController.class})
public class PublicAiExceptionHandler {
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String,Object>> rejected(ResponseStatusException error) {
        Map<String,Object> body=new LinkedHashMap<>();
        body.put("success",false);
        body.put("message",error.getReason()==null?"请求未通过校验，请刷新页面后重试。":error.getReason());
        return ResponseEntity.status(error.getStatus()).body(body);
    }
}
