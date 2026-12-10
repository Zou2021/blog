package com.zou.blog.service.miniapp;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import lombok.Data;

/** 一次搭配调用记录（rk_generation）。 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class MiniappGeneration {
    private Long id;
    private Long userId;
    private String username;
    /** SEARCH / RANDOM / REGENERATE / IMAGE_RETRY / ADAPT（会员改一改） */
    private String mode;
    private String inputText;
    /** 是否真实调用了上游并计入配额 */
    private boolean billed;
    /** PENDING / OK / REJECTED / FAILED / CACHE_HIT */
    private String status;
    private String errorCode;
    private Integer latencyMs;
    private String clientIp;
    private String createdAt;
    /** FREE / VIP / PACK */
    private String quotaSource;

    public String getCreatedAtText() {
        return MiniappTimes.display(createdAt);
    }

    public String getQuotaSourceText() {
        if ("VIP".equals(quotaSource)) return "会员";
        if ("PACK".equals(quotaSource)) return "次数包";
        if ("FREE".equals(quotaSource)) return "免费";
        return "";
    }
}
