package com.zou.blog.service.miniapp;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import lombok.Data;

/** GET /internal/admin/users/{id}/membership：用户、权益列表与此刻额度（后台用户详情页）。 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class MiniappMembership {
    private MiniappUser user;
    private List<Entitlement> entitlements = new ArrayList<Entitlement>();
    private MiniappUser.Quota quota;
    /** 最近 5 份一周菜单 / 最近 5 次冰箱想菜（含用户已删除的） */
    private List<Activity> menus = new ArrayList<Activity>();
    private List<Activity> fridges = new ArrayList<Activity>();

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Activity {
        private Long id;
        /** PENDING / DONE / FAILED */
        private String status;
        private String title;
        private String ingredients;
        private Integer days;
        private Integer servings;
        /** 菜单类型：WEEK 一周菜单 / PARTY 请客菜单（老接口没有这个字段按 WEEK） */
        private String kind;
        private String errorCode;
        private Integer latencyMs;
        private boolean deleted;
        private String createdAt;

        public String getCreatedAtText() {
            return MiniappTimes.display(createdAt);
        }

        public boolean isParty() {
            return "PARTY".equals(kind);
        }

        public String getStatusText() {
            if ("DONE".equals(status)) return "完成";
            if ("FAILED".equals(status)) return "失败";
            return "进行中";
        }

        public String getLatencyText() {
            if (latencyMs == null) return "-";
            return latencyMs >= 1000 ? String.format("%.1f 秒", latencyMs / 1000.0) : latencyMs + " ms";
        }
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Entitlement {
        private Long id;
        private String productId;
        private String productName;
        /** VIP 会员卡 / PACK 次数包 */
        private String kind;
        private Long orderId;
        private Integer credits;
        private Integer dailyLimit;
        private Long used;
        private String startsAt;
        private String expiresAt;
        private boolean active;
        private boolean revoked;
        private String note;

        public boolean isVip() {
            return "VIP".equals(kind);
        }

        public String getStartsAtText() {
            return MiniappTimes.display(startsAt);
        }

        public String getExpiresAtText() {
            return MiniappTimes.display(expiresAt);
        }

        /** 次数包「已用 3 / 15」；会员卡没有整期上限，只显示「已用 3」。 */
        public String getUsageText() {
            Integer cap = isVip() ? null : credits;
            return "已用 " + (used == null ? 0 : used) + (cap == null ? "" : " / " + cap);
        }

        public String getStateText() {
            if (revoked) return "已收回";
            if (active) return "生效中";
            return "未生效或已过期";
        }
    }
}
