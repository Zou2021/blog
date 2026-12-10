package com.zou.blog.service.miniapp;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import lombok.Data;

/**
 * 小程序首页公告。同一时刻只展示一条：上线中、在时间窗内、开始时间最晚的那条（state=SHOWING）。
 * views / taps / closes 是看到、点击、关掉的去重设备数。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class MiniappNotice {
    private Long id;
    private String text;
    /** invite / vip / browse / fridge / menu / party / about，空为不跳转 */
    private String link;
    private String linkName;
    /** INFO / WARN */
    private String level;
    private String startsAt;
    private String endsAt;
    /** 给 datetime-local 输入框回填用：yyyy-MM-ddTHH:mm */
    private String startsAtInput;
    private String endsAtInput;
    /** SHOWING 正在展示 / WAITING 未开始或被更新的一条压着 / ENDED 已结束 / OFFLINE 已下线 */
    private String state;
    private String createdBy;
    private Long views;
    private Long taps;
    private Long closes;

    public boolean isWarn() {
        return "WARN".equals(level);
    }

    public boolean isOffline() {
        return "OFFLINE".equals(state);
    }

    /** 点击率（看到的人里点了的比例），没有跳转或没人看到时为空串。 */
    public String getTapRateText() {
        if (link == null || link.isEmpty() || views == null || views <= 0 || taps == null) {
            return "";
        }
        return Math.round(taps * 100.0 / views) + "%";
    }
}
