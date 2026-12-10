package com.zou.blog.service.miniapp;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import lombok.Data;

/** 小程序操作日志一条。 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class MiniappAdminLog {
    private Long id;
    private String category;
    private String actor;
    private String action;
    private String target;
    private String detail;
    private String ip;
    private String createdAt;

    public String getCreatedAtText() {
        return MiniappTimes.display(createdAt);
    }

    public String getCategoryText() {
        if ("PAY".equals(category)) return "支付";
        if ("RISK".equals(category)) return "风控";
        if ("OPS".equals(category)) return "运维";
        return "后台";
    }

    /** 徽标样式：后台蓝、支付绿、风控红、运维灰。 */
    public String getCategoryBadge() {
        if ("PAY".equals(category)) return "badge-success";
        if ("RISK".equals(category)) return "badge-danger";
        if ("OPS".equals(category)) return "badge-secondary";
        return "badge-primary";
    }
}
