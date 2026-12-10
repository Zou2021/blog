package com.zou.blog.service.miniapp;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import lombok.Data;

/** 菜谱列表行。 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class MiniappRecipe {
    private Long id;
    private String title;
    private String dishName;
    private String cuisine;
    /** PENDING / GENERATING / READY / FAILED / SKIPPED */
    private String imageStatus;
    private String imageUrl;
    private boolean featured;
    private boolean deleted;
    private Integer viewCount;
    private Integer favoriteCount;
    private Long createdBy;
    private String createdAt;

    public String getCreatedAtText() {
        return MiniappTimes.display(createdAt);
    }
}
