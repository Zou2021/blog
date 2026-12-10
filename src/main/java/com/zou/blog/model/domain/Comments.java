package com.zou.blog.model.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * @author: 邹祥发
 * @date: 2022/7/12 08:01
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@TableName("article_comments")
public class Comments implements Serializable {
    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;
    private String nickname;
    private String email;
    private String content;
    private Date createTime;
    private Integer blogId;
    private Integer isVisible;
    private String avatar;
    private String blogUrl;
    private String province;
    private String ip;
    private Date updateTime;
    private Integer sort;
    //评论的父节点id
    private Integer parentId;
    private String parentName;
    //回复评论
    @TableField(exist = false)
    private List<Comments> replyComments = new ArrayList<>();
    @TableField(exist = false)
    private Comments parentComment;
    @TableField(exist = false)
    private Long replyCount;
    @TableField(exist = false)
    private Integer threadId;

    /**
     * 审核状态（不持久化到数据库，仅用于业务逻辑）
     * 持久化状态由 CommentAuditStatusCodec 兼容编码在 ip 字段中。
     */
    @TableField(exist = false)
    private Integer auditStatus;

    /**
     * 审核失败或拒绝原因（不持久化，仅供后台展示）
     */
    @TableField(exist = false)
    private String auditReason;

    /** Public role derived from server-persisted origin, never supplied by a comment client. */
    @TableField(exist = false)
    private String authorRole;

    /**
     * 页面上显示的头像（站内图床头像走缩略图）。只读、不入库；身份判定仍用 {@link #avatar}。
     */
    public String getAvatarThumb() {
        return com.zou.blog.util.QiniuImageUrl.avatar(avatar);
    }
}
