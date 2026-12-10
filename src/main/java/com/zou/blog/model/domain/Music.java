package com.zou.blog.model.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.Date;

/**
 * 博客音乐播放列表的一首曲目。
 *
 * <p>{@code audioUrl} 是播放器实际请求的地址，可以是任意直链（例如自己七牛上的文件），
 * 也可以是由 {@code sourceId} 解析出来的外链。两者都留着：直链用于播放，
 * sourceId 用于日后重新解析，因为外链地址不保证长期有效。</p>
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@TableName("blog_music")
public class Music implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;

    private String title;

    private String artist;

    private String album;

    private String coverUrl;

    private String audioUrl;

    /** 来源歌曲 ID（网易云），直链导入时为空。 */
    private String sourceId;

    /** 时长（秒），0 表示未知，由前端读到元数据后显示。 */
    private Integer duration;

    /** 排序，小的在前。 */
    private Integer sort;

    /** 是否上架，前台只取上架的。 */
    private Integer enabled;

    private Date createTime;

    private Date updateTime;
}
