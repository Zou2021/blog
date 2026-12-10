package com.zou.blog.web.controller.front;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.zou.blog.convert.CommentInfoConverter;
import com.zou.blog.model.domain.ArticleCustom;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.dto.DanmakuComment;
import com.zou.blog.model.enums.ArticleStatus;
import com.zou.blog.service.ArticleService;
import com.zou.blog.service.CommentService;
import com.zou.blog.service.ExplicitImageRequest;
import com.zou.blog.service.CommentSubmissionValidator;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 前台评论：发表评论、文章页 / 留言板的评论列表片段、回复树、弹幕候选池。
 * 2026-10-13 从 IndexController 拆出（逻辑未改）。
 */
@Controller
public class FrontCommentController extends FrontPageController {
    @Autowired
    private ArticleService articleService;
    @Resource
    private CommentService commentService;
    @Resource
    private CommentInfoConverter commentInfoConverter;
    @Resource
    private CommentSubmissionValidator commentSubmissionValidator;
    @Resource private com.zou.blog.service.PublicAiGuard publicAiGuard;

    /**
     * 发表评论
     * 返回评论ID供前端轮询审核状态
     */
    @ResponseBody
    @PostMapping(value = {"comments"})
    public Map<String, Object> comments(HttpServletRequest request, @RequestParam("parentCommentId") Integer parentCommentId) throws Exception {
        publicAiGuard.verify(request);
        commentSubmissionValidator.validate(request);
        publicAiGuard.comment(request, request.getParameter("content"));
        Comments comments = commentInfoConverter.map(request);
        commentService.save(comments, parentCommentId);

        // 返回评论ID供前端轮询审核状态
        Map<String, Object> result = new HashMap<>();
        result.put("success", true);
        result.put("commentId", comments.getId());
        result.put("imageRequested", ExplicitImageRequest.isCandidate(comments.getContent()));
        result.put("extendedAiWait", com.zou.blog.service.impl.aicomment.AiReplyDraft.isDetailed(
                com.zou.blog.service.impl.aicomment.AiReplyDraft.classify(ExplicitImageRequest.currentText(comments.getContent()))));
        result.put("message", "评论提交成功，正在审核中");
        return result;
    }

    /**
     * 评论列表片段
     * 用于评论审核/AI回复完成后前端无刷新更新评论区。
     */
    @GetMapping(value = "comments/fragment")
    public String commentFragment(Model model,
                                  @RequestParam("blogId") Integer blogId,
                                  @RequestParam(defaultValue = "1") int page,
                                  @RequestParam(defaultValue = "10") int size,
                                  @RequestParam(required = false) Integer commentId) {
        size = normalizePageSize(size, 10);
        if (blogId == null || blogId <= 0) {
            return this.render("post") + " :: commentList";
        }

        if (commentId != null && commentId > 0) {
            try {
                int calculatedPage = commentService.getPageNumber(blogId, commentId, size);
                if (calculatedPage > 0) {
                    page = calculatedPage;
                }
            } catch (Exception e) {
                log.error("Failed to calculate fragment page for commentId: {}", commentId, e);
            }
        }

        IPage<Comments> commentsPage = commentService.listCommentByBlogIdWithPage(blogId, page, size);
        model.addAttribute("comments", commentsPage.getRecords());
        model.addAttribute("commentsPage", commentsPage);
        model.addAttribute("commentCount", String.valueOf(commentService.commentCount(blogId)));
        return this.render("post") + " :: commentList";
    }

    /**
     * 留言页评论列表片段
     * 用于留言审核/AI回复完成后前端无刷新更新留言区。
     */
    // links 是规范地址，about 为兼容旧链接保留
    @GetMapping(value = {"comments/links/fragment", "comments/about/fragment"})
    public String aboutCommentFragment(Model model,
                                       @RequestParam(defaultValue = "1") int page,
                                       @RequestParam(defaultValue = "10") int size,
                                       @RequestParam(required = false) Integer commentId) {
        size = normalizePageSize(size, 10);
        if (commentId != null && commentId > 0) {
            try {
                int calculatedPage = commentService.getPageNumber(1, commentId, size);
                if (calculatedPage > 0) {
                    page = calculatedPage;
                }
            } catch (Exception e) {
                log.error("Failed to calculate about fragment page for commentId: {}", commentId, e);
            }
        }

        IPage<Comments> commentsPage = commentService.listCommentByBlogIdWithPage(1, page, size);
        model.addAttribute("commentsPage", commentsPage);
        model.addAttribute("commentCount", commentService.commentCount(1));
        return this.render("links") + " :: commentList";
    }

    @GetMapping("/comments/replies/tree")
    @ResponseBody
    public List<Comments> getReplyTree(@RequestParam int parentId) {
        return commentService.getReplyTreeByParentId(parentId);
    }

    /**
     * 获取所有评论（用于弹幕展示）
     *
     * @param blogUrl 博客URL
     * @return 评论列表
     */
    @GetMapping("/api/comments/all")
    @ResponseBody
    public List<Comments> getAllComments(@RequestParam String blogUrl) {
        int blogId = resolveCommentBlogId(blogUrl);
        return commentService.listCommentByBlogId(blogId);
    }

    /**
     * 弹幕墙候选池：返回该留言区全部一级可见留言，随机由前端洗牌。
     *
     * <p>原来这里有个 limit 参数（默认 50，服务端 ORDER BY RAND() 抽样）。去掉它
     * 有两个原因：一是 RAND() 并不省扫描——它照样要读全部候选行再排序，实测比
     * 直接全量取回还慢；二是抽样让单次访问只能看到那几十条，反复循环。
     * 老页面仍可能带 ?limit=50 过来，Spring 会忽略未声明的参数，不会报错。</p>
     */
    @GetMapping("/api/comments/danmaku")
    @ResponseBody
    public List<DanmakuComment> getDanmakuComments(@RequestParam String blogUrl) {
        int blogId = resolveCommentBlogId(blogUrl);
        return commentService.listDanmakuRootComments(blogId);
    }

    private int resolveCommentBlogId(String blogUrl) {
        // 留言板的规范地址是 /links，/about 是保留的旧地址，两者指向同一块留言区（blogId=1）。
        // 存量评论的 blog_url 一直是 about，这里两个都认，避免任何一侧漏掉。
        if ("about".equals(blogUrl) || "links".equals(blogUrl)) {
            return 1;
        }
        ArticleCustom article = articleService.findByArticleUrl(blogUrl, ArticleStatus.PUBLISH.getStatus());
        return article != null ? article.getId() : 1;
    }
}
