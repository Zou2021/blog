package com.zou.blog.model.dto;

import lombok.Data;

@Data
public class CommentReplyCount {
    private Integer rootId;
    private Long replyCount;
}
