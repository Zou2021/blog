package com.zou.blog.web.controller.front;

import cn.hutool.core.util.StrUtil;
import cn.hutool.extra.servlet.ServletUtil;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.github.pagehelper.PageInfo;
import com.zou.blog.model.domain.ArticleCustom;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.dto.MaydayConst;
import com.zou.blog.model.enums.ArticleStatus;
import com.zou.blog.model.enums.PageNumber;
import com.zou.blog.model.enums.PostType;
import com.zou.blog.service.ArticleService;
import com.zou.blog.service.CategoryService;
import com.zou.blog.service.CommentService;
import com.zou.blog.service.weather.WeatherService;
import com.zou.blog.util.BlogTheme;
import com.zou.blog.util.IpParseUtil;
import com.zou.blog.util.QiniuImageUrlUtil;
import com.zou.blog.util.ReadingTimeEstimator;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.view.RedirectView;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.util.List;

/**
 * 前台页面：首页、天气片段、归档、文章页、留言板（/links，/about 301 过去）、自建页。
 * 2026-10-13 按路由拆开：评论接口在 FrontCommentController，分类 / 标签 / 搜索 / RSS 在 ArticleTaxonomyController，
 * 烟花 / 纪念日 / 每日一句这类独立页在 CustomPageController，文章 AI 助手在 ArticleAiChatController；搬走的方法逐行未改。
 */
@Controller
public class IndexController extends FrontPageController {
    @Autowired
    private ArticleService articleService;
    @Autowired
    private CategoryService categoryService;
    @Resource
    private CommentService commentService;
    @Resource
    private WeatherService weatherService;

    /**
     * 请求首页
     *
     * @param model
     * @return 模板路径
     */
    @GetMapping(value = {"/", "index"})
    public String index(Model model, HttpServletRequest request) {
        // 调用方法渲染首页
        return this.index(model, 1, request);
    }

    /**
     * 天气小组件的内容（首页卡片 + 页脚），blog-weather.js 在页面加载后请求，按访客 IP 渲染 weather.html。
     * 定位按 IP 缓存 6 小时、天气按城市缓存 10 分钟，浏览器侧再私有缓存 10 分钟，换页不重复请求。
     */
    @GetMapping(value = "weather/fragment")
    public String weatherFragment(Model model, HttpServletRequest request, HttpServletResponse response) {
        String ip = IpParseUtil.getIpAddr(request);
        boolean firefly = BlogTheme.FIREFLY.equals(request.getAttribute(BlogTheme.REQUEST_ATTRIBUTE));
        model.addAttribute("weather", firefly ? weatherService.getWeatherWithCurrentMetrics(ip) : weatherService.getWeather(ip));
        response.setHeader(HttpHeaders.CACHE_CONTROL, "private, max-age=600");
        return this.render("weather");
    }

    /**
     * 首页分页
     *
     * @return 模板路径/themes/{theme}/index
     */
    @GetMapping(value = "page/{page}")
    public String index(Model model, @PathVariable(value = "page") Integer page, HttpServletRequest request) {
        addWeatherPlaceholder(model);
        page = page < 0 || page > MaydayConst.MAX_PAGE ? 1 : page;
        // 默认显示条数
        Integer limit = StrUtil.isEmpty(MaydayConst.OPTIONS.get("index_article")) ? PageNumber.POST_INDEX_lIMIT.getLimit() : Integer.parseInt(MaydayConst.OPTIONS.get("index_article"));
        ArticleCustom articleCustom = new ArticleCustom();
        articleCustom.setArticleStatus(ArticleStatus.PUBLISH.getStatus());
        PageInfo<ArticleCustom> pageInfo = articleService.findHomePageArticle(page, limit, articleCustom);
        if (pageInfo.getList() != null) {
            pageInfo.getList().forEach(article -> article.setArticleThumbnail(
                    QiniuImageUrlUtil.homeThumbnail(article.getArticleThumbnail())));
        }
        Object theme = request.getAttribute(BlogTheme.REQUEST_ATTRIBUTE);
        if (pageInfo.getPageNum() <= 1 && (BlogTheme.FIREFLY.equals(theme) || BlogTheme.JOURNAL.equals(theme))) {
            // 首页列表按更新时间排，横幅按发布时间取最新的公开文章。
            List<ArticleCustom> latest = articleService.findLatestSidebarArticles(
                    ArticleStatus.PUBLISH.getStatus(), PostType.POST_TYPE_POST.getValue(), 1);
            if (!latest.isEmpty()) {
                model.addAttribute("homeBannerCover", StrUtil.trim(latest.get(0).getArticleThumbnail()));
            }
        }
        model.addAttribute("articles", pageInfo);
        model.addAttribute("totalCommentCount", commentService.totalCommentCount());
        model.addAttribute("categoryCount", categoryService.findCategory().size());
        return this.render("index");
    }

    /**
     * 归档
     *
     * @param model
     * @return
     * @throws Exception
     */
    @GetMapping(value = "archives")
    public String archives(Model model, HttpServletRequest request) throws Exception {
        addWeatherPlaceholder(model);
        // 列表 HTML 已在服务层拼好并缓存，模板只负责输出，见 ArchiveHtmlRenderer
        model.addAttribute("archivesHtml", articleService.archivesHtml());
        return this.render("archives");
    }

    /**
     * 文章页
     *
     * @param model
     * @param articleUrl 文章url
     * @return
     */
    @GetMapping(value = {"post/{articleUrl}", "post/{articleUrl}.html"})
    public String post(Model model,
                       @PathVariable(value = "articleUrl") String articleUrl,
                       HttpServletRequest request,
                       @RequestParam(defaultValue = "1") int page,
                       @RequestParam(defaultValue = "10") int size,
                       @RequestParam(required = false) Integer commentId) throws Exception {
        size = normalizePageSize(size, 10);
        addWeatherPlaceholder(model);

        ArticleCustom articleCustom = articleService.findByArticleUrl(articleUrl, ArticleStatus.PUBLISH.getStatus());
        if (articleCustom == null) {
            return this.render_404();
        }
        if (!checkRepeatIp(request, articleCustom.getId())) {
            updateArticleViews(articleCustom.getId(), articleCustom.getArticleViews());
        }
        model.addAttribute("article", articleCustom);

        List<ArticleCustom> readingNavigation = articleService.findSidebarArticles(
                ArticleStatus.PUBLISH.getStatus(),
                PostType.POST_TYPE_POST.getValue()
        );
        for (int index = 0; index < readingNavigation.size(); index++) {
            ArticleCustom navigationArticle = readingNavigation.get(index);
            if (articleCustom.getId().equals(navigationArticle.getId())) {
                model.addAttribute("previousArticle", index > 0 ? readingNavigation.get(index - 1) : null);
                model.addAttribute(
                        "nextArticle",
                        index + 1 < readingNavigation.size() ? readingNavigation.get(index + 1) : null
                );
                break;
            }
        }

        // 如果携带commentId，重新计算页码
        if (commentId != null && commentId > 0) {
            try {
                int calculatedPage = commentService.getPageNumber(articleCustom.getId(), commentId, size);
                if (calculatedPage > 0) {
                    page = calculatedPage;
                }
            } catch (Exception e) {
                log.error("Failed to calculate page number for commentId: {}", commentId, e);
            }
        }

        //根据文章id查询评论列表(分页)
        IPage<Comments> commentsPage = commentService.listCommentByBlogIdWithPage(articleCustom.getId(), page, size);
        model.addAttribute("comments", commentsPage.getRecords());
        model.addAttribute("commentsPage", commentsPage);

        //根据文章id查询评论数
        long views = commentService.commentCount(articleCustom.getId());
        model.addAttribute("commentCount", String.valueOf(views));
        //预计阅读时间
        int time = ReadingTimeEstimator.estimateMinutes(articleCustom.getArticleContentMd());
        model.addAttribute("readTime", time);

        return this.render("post");
    }

    /**
     * 检测同一IP十秒以内重复访问同一篇文章
     *
     * @param request
     * @param id      文章id
     * @return
     */
    public boolean checkRepeatIp(HttpServletRequest request, int id) {
        String value = ServletUtil.getClientIP(request) + ":" + id;
        Integer count = cache.hget("hits:frequency", value);
        if (count != null && count > 0) {
            return true;
        }
        cache.hset("hits:frequency", value, 1, MaydayConst.IP_REPEAT_TIME);
        return false;
    }

    /**
     * 修改文章点击率
     *
     * @param id
     * @param views
     */
    public void updateArticleViews(Integer id, Long views) {
        // 直接走 SQL 原子自增。
        //
        // 原来的做法是"从本地 MapCache 读计数 -> 加一 -> 用页面加载时读到的旧 views 作基数回写"，
        // 有两个问题：并发请求会基于同一个旧基数互相覆盖，浏览量丢失甚至回退；
        // 而且 MapCache 全池只有 1024 条且是 LRU，未达阈值的计数会被别的 key 挤掉。
        articleService.increaseArticleViews(id);
    }

    /**
     * 友链
     *
     * @param model
     * @return
     */
    /**
     * /about 与 /links 是同一个留言板。规范地址早就指向 /links，但爬虫仍在深翻 /about?page=N
     * （10 天 481 次，未命中缓存 0.25 s），直接 301 过去，参数原样带上。
     */
    @GetMapping("about")
    public RedirectView about(HttpServletRequest request) {
        String query = request.getQueryString();
        RedirectView view = new RedirectView("/links" + (StrUtil.isBlank(query) ? "" : "?" + query), true);
        view.setStatusCode(HttpStatus.MOVED_PERMANENTLY);
        view.setExposeModelAttributes(false);
        return view;
    }

    @GetMapping("links")
    public String links(Model model, HttpServletRequest request,
                        @RequestParam(defaultValue = "1") int page,
                        @RequestParam(defaultValue = "10") int size,
                        @RequestParam(required = false) Integer commentId) {
        size = normalizePageSize(size, 10);
        addWeatherPlaceholder(model);

        // 如果携带commentId，重新计算页码
        if (commentId != null && commentId > 0) {
            try {
                int calculatedPage = commentService.getPageNumber(1, commentId, size);
                if (calculatedPage > 0) {
                    page = calculatedPage;
                }
            } catch (Exception e) {
                log.error("Failed to calculate page number for commentId: {}", commentId, e);
            }
        }

        // 分页查询评论
        IPage<Comments> commentsPage = commentService.listCommentByBlogIdWithPage(1, page, size);
        model.addAttribute("commentsPage", commentsPage);

        // 查询总评论数
        long totalComments = commentService.commentCount(1);
        model.addAttribute("commentCount", totalComments);

        return this.render("links");
    }

    /**
     * 自建页面
     *
     * @param
     * @param model
     * @return
     */
    @GetMapping(value = "/{articleUrl}")
    public String page(@PathVariable String articleUrl, Model model, HttpServletRequest request) {
        addWeatherPlaceholder(model);
        ArticleCustom articleCustom = articleService.findByArticleUrl(articleUrl, ArticleStatus.PUBLISH.getStatus());
        if (articleCustom == null) {
            return this.render_404();
        }
        if (!checkRepeatIp(request, articleCustom.getId())) {
            updateArticleViews(articleCustom.getId(), articleCustom.getArticleViews());
        }
        model.addAttribute("article", articleCustom);
        return this.render("page");
    }
}
