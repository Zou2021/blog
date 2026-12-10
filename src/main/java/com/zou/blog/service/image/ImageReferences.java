package com.zou.blog.service.image;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 一张图片被哪些地方用着。删之前给人看的，所以文章要能点进去，评论按条数汇总。 */
public final class ImageReferences {

    public static final ImageReferences NONE = new ImageReferences();

    private final List<ArticleRef> articles = new ArrayList<>();
    private final List<Integer> commentIds = new ArrayList<>();
    private int commentAvatars;
    private final List<String> siteFiles = new ArrayList<>();

    void addArticle(ArticleRef article) {
        for (ArticleRef existing : articles) {
            if (existing.getId() == article.getId()) {
                return;
            }
        }
        articles.add(article);
    }

    void addComment(int commentId) {
        if (!commentIds.contains(commentId)) {
            commentIds.add(commentId);
        }
    }

    void addCommentAvatar() {
        commentAvatars++;
    }

    void addSiteFile(String path) {
        if (!siteFiles.contains(path)) {
            siteFiles.add(path);
        }
    }

    public List<ArticleRef> getArticles() {
        return Collections.unmodifiableList(articles);
    }

    public List<Integer> getCommentIds() {
        return Collections.unmodifiableList(commentIds);
    }

    public int getCommentAvatars() {
        return commentAvatars;
    }

    /** 站点模板 / 脚本里写死的引用。删了页面直接裂图，后台不允许删。 */
    public List<String> getSiteFiles() {
        return Collections.unmodifiableList(siteFiles);
    }

    public boolean isUsedBySite() {
        return !siteFiles.isEmpty();
    }

    public int getTotal() {
        return articles.size() + commentIds.size() + commentAvatars + siteFiles.size();
    }

    public boolean isUnused() {
        return getTotal() == 0;
    }

    /** 给删除确认框看的一行摘要。 */
    public List<String> describe() {
        List<String> lines = new ArrayList<>();
        for (ArticleRef article : articles) {
            lines.add((article.isRecycled() ? "回收站文章《" : "文章《") + article.getTitle() + "》");
        }
        if (!commentIds.isEmpty()) {
            lines.add(commentIds.size() + " 条评论正文");
        }
        if (commentAvatars > 0) {
            lines.add(commentAvatars + " 条评论的头像");
        }
        for (String file : siteFiles) {
            lines.add("站点文件 " + file);
        }
        return lines;
    }

    public static final class ArticleRef {
        /** mayday_article.article_status：2 是回收站 */
        private static final int RECYCLED = 2;

        private final int id;
        private final String title;
        private final int status;

        public ArticleRef(int id, String title, Integer status) {
            this.id = id;
            this.title = title == null || title.trim().isEmpty() ? "（无标题 #" + id + "）" : title.trim();
            this.status = status == null ? 0 : status;
        }

        public int getId() {
            return id;
        }

        public String getTitle() {
            return title;
        }

        public boolean isRecycled() {
            return status == RECYCLED;
        }
    }
}
