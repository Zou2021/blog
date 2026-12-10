package com.zou.blog.model.dto;

import lombok.Data;

/**
 * 网易云搜索出来的一条候选曲目。
 *
 * <p>不是库里的数据，只在后台搜索页上活一次：确认后点"一键添加"，
 * 由 {@code MusicService#addFromNetease} 重新按 ID 解析一遍再入库，
 * 所以这里的字段只用于让人看清楚这是不是想要的那首。</p>
 */
@Data
public class NeteaseSong {

    /** 网易云歌曲 ID，一键添加时回传的就是它。 */
    private String songId;

    private String title;

    private String artist;

    private String album;

    private String coverUrl;

    /** 时长（秒）。 */
    private Integer duration;

    /** 时长的展示形式，如 3:58；拿不到时长时是 —。在这儿算好，省得模板里拼。 */
    private String durationText;

    /**
     * 外链大概率放不出来。
     *
     * <p>取自详情里的 {@code fee}：非 0 表示这首歌有版权限制，外链会被 302 到 404 页。
     * 这里只是事前提醒，真正能不能放以添加时的实际探测为准。</p>
     */
    private boolean copyrightRestricted;
    /** 放不了整首的原因（版权受限 / 只有试听片段），页面上作为提示。 */
    private String restrictionReason;

    /** 播放列表里已经有这首（按 sourceId 比对），前端把按钮置灰。 */
    private boolean alreadyAdded;
}
