package com.zou.blog.web.controller.front;

import cn.hutool.core.util.StrUtil;
import com.github.pagehelper.PageInfo;
import com.sun.syndication.io.FeedException;
import com.zou.blog.model.domain.Article;
import com.zou.blog.model.domain.ArticleCustom;
import com.zou.blog.model.domain.Category;
import com.zou.blog.model.domain.Tag;
import com.zou.blog.model.dto.MaydayConst;
import com.zou.blog.model.enums.ArticleStatus;
import com.zou.blog.model.enums.PageNumber;
import com.zou.blog.service.ArticleService;
import com.zou.blog.service.CategoryService;
import com.zou.blog.service.FeedService;
import com.zou.blog.service.TagService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.server.ResponseStatusException;

import javax.servlet.http.HttpServletRequest;

/**
 * 按分类 / 标签 / 关键词翻文章列表，以及 RSS。
 * 2026-10-13 从 IndexController 拆出（逻辑未改）。
 */
@Controller
public class ArticleTaxonomyController extends FrontPageController {
    @Autowired
    private ArticleService articleService;
    @Autowired
    private FeedService feedService;
    @Autowired
    private CategoryService categoryService;
    @Autowired
    private TagService tagService;

    /**
     * 分类页
     *
     * @return
     */
    @GetMapping(value = "category/{cateUrl}")
    public String categories(Model model, @PathVariable String cateUrl, HttpServletRequest request) {
        return this.categories(model, cateUrl, 1, request);
    }

    @GetMapping(value = "category/{cateUrl}/{page}")
    public String categories(Model model, @PathVariable String cateUrl, @PathVariable Integer page, HttpServletRequest request) {
        // 验证是否存在该路径
        Category category = categoryService.findByCateUrl(cateUrl);
        if (category == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "分类不存在");
        }
        addWeatherPlaceholder(model);
        Integer limit = PageNumber.POST_INDEX_lIMIT.getLimit();
        page = page < 0 || page > MaydayConst.MAX_PAGE ? 1 : page;
        PageInfo<ArticleCustom> info = articleService.findArtileByCategory(page, limit, category, ArticleStatus.PUBLISH.getStatus());
        model.addAttribute("articles", info);
        model.addAttribute("type", "分类");
        model.addAttribute("url", "category/" + category.getCategoryUrl());
        model.addAttribute("keywords", category.getCategoryName());
        return this.render("page-category");
    }

    /**
     * 标签页
     *
     * @return
     */
    @GetMapping(value = "tags/{tagUrl}")
    public String tags(Model model, @PathVariable String tagUrl, HttpServletRequest request) {
        return this.tags(model, tagUrl, 1, request);
    }

    @GetMapping(value = "tags/{tagUrl}/{page}")
    public String tags(Model model, @PathVariable String tagUrl, @PathVariable Integer page, HttpServletRequest request) {
        // 验证是否存在该路径
        Tag tag = tagService.findByTagUrl(tagUrl);
        if (tag == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "标签不存在");
        }
        addWeatherPlaceholder(model);
        Integer limit = PageNumber.POST_INDEX_lIMIT.getLimit();
        page = page < 0 || page > MaydayConst.MAX_PAGE ? 1 : page;
        PageInfo<ArticleCustom> info = articleService.findArtileByTag(page, limit, tag, ArticleStatus.PUBLISH.getStatus());
        model.addAttribute("articles", info);
        model.addAttribute("type", "标签");
        model.addAttribute("url", "tags/" + tag.getTagUrl());
        model.addAttribute("keywords", tag.getTagName());
        return this.render("page-category");
    }

    /**
     * 标题搜索
     *
     * @return
     */
    @GetMapping(value = "search")
    public String searchQuery(Model model,
                              @RequestParam(name = "q", defaultValue = "") String keywords,
                              @RequestParam(name = "page", defaultValue = "1") Integer page,
                              HttpServletRequest request) {
        return renderSearch(model, keywords, page, request);
    }

    @GetMapping(value = "search/{keywords}")
    public String search(Model model, @PathVariable String keywords, HttpServletRequest request) {
        return renderSearch(model, keywords, 1, request);
    }

    @GetMapping(value = "search/{keywords}/{page}")
    public String search(Model model, @PathVariable String keywords, @PathVariable Integer page, HttpServletRequest request) {
        return renderSearch(model, keywords, page, request);
    }

    private String renderSearch(Model model, String keywords, Integer page, HttpServletRequest request) {
        addWeatherPlaceholder(model);
        Integer limit = PageNumber.POST_INDEX_lIMIT.getLimit();
        page = page == null || page < 1 || page > MaydayConst.MAX_PAGE ? 1 : page;
        String normalizedKeywords = keywords == null ? "" : keywords.trim().replaceAll("\\s+", " ");

        PageInfo<Article> info = articleService.findArticleByKeywords(normalizedKeywords, page, limit);

        model.addAttribute("articles", info);
        model.addAttribute("type", "搜索");
        model.addAttribute("keywords", normalizedKeywords);
        model.addAttribute("url", "search");
        return this.render("page-category");
    }

    /**
     * 文章rss
     *
     * @return
     * @throws FeedException
     */
    @GetMapping(value = {"feed", "feed.xml", "index.xml", "atom", "atom.xml",
            "rss", "rss.xml", "rss2.xml", "feed/atom", "feed/rss"}, produces = "application/xml;charset=UTF-8")
    @ResponseBody
    public ResponseEntity<String> rss(WebRequest request) throws FeedException {
        String rssNumber = MaydayConst.OPTIONS.get("rss_number");
        int limit = StrUtil.isBlank(rssNumber) ? 20 : Integer.parseInt(rssNumber.trim());
        // 订阅器会定时轮询；XML 与 ETag 一起缓存在 FeedService（文章或设置变了才重算），
        // 没变时带 If-None-Match 来的请求直接 304。rss.xml / feed/atom 等别名是给友链聚合器探测用的。
        FeedService.Feed feed = feedService.build(limit);
        if (request.checkNotModified(feed.getEtag())) {
            return null;
        }
        return ResponseEntity.ok().eTag(feed.getEtag()).body(feed.getXml());
    }
}
