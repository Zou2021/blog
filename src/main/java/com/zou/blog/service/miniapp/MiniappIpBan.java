package com.zou.blog.service.miniapp;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import lombok.Data;

/**
 * IP 封禁记录。source=ADMIN 是后台手工封禁（整站拦截、禁用其名下账号）；
 * source=AUTO 是同 IP 注册超限的自动记录：只拦注册、到 expiresAt 自动解除、不影响已有账号。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class MiniappIpBan {
    private Long id;
    private String ip;
    private String reason;
    /** AUTO / ADMIN */
    private String source;
    private String createdBy;
    private String bannedAt;
    private String expiresAt;
    private Integer affectedUsers;
    /** 是否仍生效（老后端没有这一项时为 null，按生效处理）。 */
    private Boolean active;

    public boolean isAuto() {
        return "AUTO".equals(source);
    }

    /** 已到期（只有带到期时间的记录会到期）。 */
    public boolean isExpired() {
        return active != null && !active;
    }

    public String getBannedAtText() {
        return MiniappTimes.display(bannedAt);
    }

    public String getExpiresAtText() {
        return MiniappTimes.display(expiresAt);
    }
}
