package com.zou.blog.email;

import com.zou.blog.util.BlogIdentity;
import com.zou.blog.mapper.generator.ArticleMapper;
import com.zou.blog.model.domain.Article;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.enums.EmailNotificationType;
import com.zou.blog.service.impl.aicomment.AiCommentContent;
import com.zou.blog.util.CommentOrigin;
import org.springframework.stereotype.Component;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.TextNode;

/** Enqueued in the same transaction as the visibility change; never mailed to the blocked author. */
@Component
public class BlockedCommentNotification {
    private final ArticleMapper articles;
    private final EmailService mail;
    public BlockedCommentNotification(ArticleMapper articles,EmailService mail){this.articles=articles;this.mail=mail;}
    public void enqueue(Comments comment,String reason){
        if(comment==null||comment.getId()==null||CommentOrigin.isAi(comment.getIp()))return;
        String recipient=BlogIdentity.ownerEmail();
        if(recipient.isEmpty())return;
        Article article=articles.selectById(comment.getBlogId());
        boolean reply=comment.getParentId()!=null&&comment.getParentId()>0;
        mail.sendHtmlEmail("comment:"+comment.getId()+":blocked-review",EmailNotificationType.BLOGGER_COMMENT_BLOCKED,
                comment.getId(),recipient,"有"+(reply?"回复":"留言")+"被屏蔽，待人工复核 - Mayday博客",
                BlogEmailTemplateRenderer.renderBlockedForBlogger(comment.getId(),comment.getNickname(),
                        article==null?"站点留言":article.getArticleTitle(),reviewContent(comment.getContent()),reason,reply));
    }

    private static String reviewContent(String content){
        Document fragment=Jsoup.parseBodyFragment(com.zou.blog.util.CommentContentHtml.normalizeStoredHtml(AiCommentContent.convertEmojisToHtml(content)));
        fragment.outputSettings().prettyPrint(false);
        fragment.select("a").unwrap();
        for(Element image:fragment.select("img")){
            String src=image.attr("src");
            if(!com.zou.blog.service.CommentImageDataUrlResolver.isTrustedImageUrl(src)
                    &&!src.startsWith("/static/img/emoji/")&&!src.startsWith(BlogIdentity.siteUrl()+"/static/img/emoji/")){
                image.replaceWith(new TextNode("[外部图片："+src+"]"));
            }
        }
        return fragment.body().html();
    }
}
