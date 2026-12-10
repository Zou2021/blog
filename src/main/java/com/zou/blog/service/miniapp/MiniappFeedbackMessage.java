package com.zou.blog.service.miniapp;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class MiniappFeedbackMessage {
    private long id;
    private long feedbackId;
    private String kind;
    private String content;
    private int imageCount;
    private String createdAt;

    public String getCreatedAtText() {
        return MiniappTimes.display(createdAt);
    }
}
