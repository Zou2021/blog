package com.zou.blog.model.domain;

import lombok.Data;

@Data
public class ArticleAiTask {
    private String id;
    private String ownerKey;
    private Integer articleId;
    private String clientIp;
    private String requestJson;
    private String status;
    private String resultJson;
}
