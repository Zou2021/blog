package com.zou.blog.model.dto;

import lombok.Data;

/**
 * 弹幕墙用的一级留言投影。
 *
 * <p>刻意不复用 {@code Comments} 实体：那个实体有 22 个字段，弹幕墙的
 * {@code collectMessagesFromRecords} 只读 id / nickname / avatar / content 四个，
 * 其余 14 个在响应里是 null 却照样占位，实测每行 571 字节。换成本投影后
 * 每行约 165 字节，这是「全量下发」能成立的前提。</p>
 *
 * <p>字段增减前先确认 links.html 的弹幕墙真的要用，别把它退化回整实体。</p>
 */
@Data
public class DanmakuComment {

    private Integer id;

    private String nickname;

    private String avatar;

    /** 已经过 CommentContentHtml.normalizeStoredHtml 规范化的正文 HTML。 */
    private String content;

    /** 弹幕墙显示用的头像（站内图床头像走缩略图），只读。 */
    public String getAvatarThumb() {
        return com.zou.blog.util.QiniuImageUrl.avatar(avatar);
    }
}
