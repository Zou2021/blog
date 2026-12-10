package com.zou.blog.service.miniapp;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import lombok.Data;

/** GET /internal/admin/overview 的数字卡片。 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class MiniappOverview {
    private java.util.Map<String,Object> kitchen;
    private long users;
    private long usersToday;
    private long activeUsers24h;
    private long generations24h;
    private long billedText24h;
    private long images24h;
    private long recipes;
    private long recipesReady;
    private long feedbackOpen;
    private long bannedIps;
    /** 后端是否在用内置示例菜谱与占位图（演示模式）。 */
    private boolean aiStub;
    private boolean imageEnabled;
    /** 24 小时成功出菜 */
    private long okText24h;
    /** 订单与会员：24 小时到账单数、现网实收（分）、卡住未到账的单 */
    private long paidOrders24h;
    private long revenueFen24h;
    private long revenueFen30d;
    private long pendingOrders;
    private long activeMembers;
    private long packUsers;
    /** 一周菜单 */
    private long menus24h;
    private long menusFailed24h;
    /** 当前规则（按小程序后端配置渲染说明文字；老后端没有时为 0） */
    private int freeLimit;
    private int windowHours;
    private int userAttemptLimit;
    private int paidAttemptLimit;
    private int ipRegisterLimit;
    private int vipDailyLimit;
    private int menuDailyLimit;
    /** 虚拟支付沙箱开着（测完必须关） */
    private boolean sandboxEnabled;
    private boolean draining;
    /** 冰箱里有什么：24 小时次数 / 没想出来；每 24 小时会员 / 免费可用次数 */
    private long fridge24h;
    private long fridgeFailed24h;
    private int fridgeDailyLimit;
    private int fridgeFreeDailyLimit;
    /** 24 小时「改一改」次数；一周菜单 / 请客菜单份数（menus24h 是两者合计） */
    private long adapt24h;
    private long weekMenus24h;
    private long partyMenus24h;
    /** 全站文本总闸：窗口内真正调了上游的次数（搭配 + 菜单 + 冰箱）/ 上限（0 = 不限）/ 已用百分比 */
    private long upstreamCalls24h;
    private int globalWindowLimit;
    private int upstreamPercent;
    /** 排队中的任务：搭配 / 会员菜单与冰箱 */
    private int textQueueSize;
    private int memberQueueSize;

    /** 总闸用量的提示色：80% 以上红、50% 以上黄，否则绿。 */
    public String getUpstreamBadge() {
        if (globalWindowLimit <= 0) {
            return "badge-secondary";
        }
        return upstreamPercent >= 80 ? "badge-danger" : upstreamPercent >= 50 ? "badge-warning" : "badge-success";
    }

    public String getRevenue24hText() {
        return MiniappOrder.yuan(revenueFen24h);
    }

    public String getRevenue30dText() {
        return MiniappOrder.yuan(revenueFen30d);
    }
}
