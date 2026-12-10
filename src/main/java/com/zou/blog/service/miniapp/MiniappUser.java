package com.zou.blog.service.miniapp;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import lombok.Data;

/** 小程序用户（后台看全量，不脱敏）。 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class MiniappUser {
    private java.util.Map<String,Object> kitchen;
    private Long id;
    private String username;
    private String nickname;
    private String email;
    private String phone;
    private String registerIp;
    private String lastLoginIp;
    /** 1 正常 0 禁用 */
    private Integer status;
    /** IP_BAN / ADMIN */
    private String disabledReason;
    private String createdAt;
    private String lastLoginAt;
    private Integer billed24h;
    private Integer favorites;
    /** 微信一键登录建的微信账号（guest=1，还没绑定邮箱）。 */
    private boolean guest;
    /** 通过谁分享的链接进来的（用户 id）。 */
    private Long invitedBy;
    /** 此刻的额度（与小程序一致）；老版本后端没有这一项时为 null */
    private Quota quota;

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Quota {
        /** 免费额度：每 24 小时上限 / 窗口内已用 */
        private Integer limit;
        private Integer used;
        /** 此刻合计可用：免费剩余 + 会员 + 次数包 */
        private Integer remaining;
        private Integer freeRemaining;
        private Integer packCredits;
        private String nextAvailableAt;
        private Member member;
        private Feature adapt;
        private Feature fridge;
        private Feature menu;

        public String getNextAvailableAtText() {
            return MiniappTimes.display(nextAvailableAt);
        }
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Feature {
        private Integer limit;
        private Integer used;
        private Integer remaining;
        private String nextAvailableAt;
        public String getNextAvailableAtText() { return MiniappTimes.display(nextAvailableAt); }
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Member {
        private String name;
        private String expiresAt;
        private Integer dailyLimit;
        private Integer dailyUsed;

        public String getExpiresAtText() {
            return MiniappTimes.display(expiresAt);
        }
    }

    public boolean isEnabled() {
        return status != null && status == 1;
    }

    public String getCreatedAtText() {
        return MiniappTimes.display(createdAt);
    }

    public String getLastLoginAtText() {
        return MiniappTimes.display(lastLoginAt);
    }
}
