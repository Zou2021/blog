package com.zou.blog.service.miniapp;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import lombok.Data;

/** 用户反馈。 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class MiniappFeedback {
    private Long id;
    private Long userId;
    private String username;
    private Long recipeId;
    private String content;
    private String contact;
    private boolean handled;
    private String createdAt;
    /** 管理员回复（空 = 还没回复），用户在小程序「意见反馈 → 我的反馈」里看到 */
    private String reply;
    private String repliedAt;
    /** 用户看过回复没有（没有回复时为 true） */
    private boolean replyRead = true;

    public String getCreatedAtText() {
        return MiniappTimes.display(createdAt);
    }

    public String getRepliedAtText() {
        return MiniappTimes.display(repliedAt);
    }

    public boolean isReplied() {
        return reply != null && !reply.trim().isEmpty();
    }
}
