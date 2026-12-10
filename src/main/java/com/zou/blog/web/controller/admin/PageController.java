package com.zou.blog.web.controller.admin;

import javax.servlet.http.HttpServletRequest;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.server.ResponseStatusException;

import com.github.pagehelper.PageInfo;
import com.zou.blog.model.domain.Article;
import com.zou.blog.model.domain.ArticleCustom;
import com.zou.blog.model.domain.Log;
import com.zou.blog.model.domain.User;
import com.zou.blog.model.dto.JsonResult;
import com.zou.blog.model.dto.LogConstant;
import com.zou.blog.model.dto.MaydayConst;
import com.zou.blog.model.enums.MaydayEnums;
import com.zou.blog.model.enums.PostType;
import com.zou.blog.service.ArticleService;
import com.zou.blog.util.ArticleThumbnailUtil;

import cn.hutool.core.date.DateUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.extra.servlet.ServletUtil;

@Controller
@RequestMapping("/admin/page")
public class PageController extends BaseController {
	@Autowired
	private ArticleService articleService;

	/**
	 * 显示所有页面
	 * 
	 * @param model
	 * @param page
	 * @param limit
	 * @return
	 */
	@GetMapping
	public String page(Model model, @RequestParam(value = "page", defaultValue = "1") int page,
			@RequestParam(value = "limit", defaultValue = "10") int limit,
			@RequestParam(value = "status", defaultValue = "0") int status) {
		ArticleCustom articleCustom = new ArticleCustom();
		articleCustom.setArticleStatus(status);
		articleCustom.setArticlePost(PostType.POST_TYPE_PAGE.getValue());
		PageInfo<ArticleCustom> pageInfo = articleService.findHomePageArticle(page, limit, articleCustom);
		model.addAttribute("info", pageInfo);
		// 已发布条数
		model.addAttribute("published", articleService.countByStatus(0, PostType.POST_TYPE_PAGE.getValue()));
		// 草稿条数
		model.addAttribute("draft", articleService.countByStatus(1, PostType.POST_TYPE_PAGE.getValue()));
		model.addAttribute("status", status);
		return "admin/admin_page";
	}

	/**
	 * 新建页面
	 * 
	 * @return
	 */
	@GetMapping(value = "/new")
	public String newPage() {
		return "admin/admin_new_page";
	}

	/**
	 * 保存页面
	 * 
	 * @param article
	 * @param tags
	 * @param categorys
	 * @param request
	 * @return
	 */
	@PostMapping(value = "/new/save")
	@ResponseBody
	public JsonResult save(Article article, HttpServletRequest request) {
		try {
			if (StrUtil.isEmpty(article.getArticleTitle())) {
				return new JsonResult(false, "标题不能为空");
			}
			if (article.getId() == null) {
				// 判断文章链接是否重复
				if (!StrUtil.isEmpty(article.getArticleUrl())) {
					// 查询url是否重复
					int repeat = articleService.findRepeatByUrl(article.getArticleUrl());
					if (repeat != 0) {
						return new JsonResult(false, "路径已存在");
					}
				}
				User user = (User) request.getSession().getAttribute(MaydayConst.USER_SESSION_KEY);
				article.setUserId(user.getUserId());
				article.setArticleNewstime(DateUtil.date());
				article.setArticleUpdatetime(DateUtil.date());
				// 如果自定义链接为空则按时间戳生成链接
				if (StrUtil.isEmpty(article.getArticleUrl())) {
					article.setArticleUrl(String.valueOf(System.currentTimeMillis() / 1000));
				}
				// 如果没有选择略缩图则随机一张图
				if (StrUtil.isEmpty(article.getArticleThumbnail())) {
					article.setArticleThumbnail(ArticleThumbnailUtil.randomThumbnailUrl());
				}
				articleService.save(article, null, null);
				// 添加日志
				logService.save(new Log(LogConstant.PUBLISH_AN_PAGE, LogConstant.SUCCESS,
						ServletUtil.getClientIP(request), DateUtil.date()));
			} else {
				// 如果没有选择略缩图则随机一张图
				if (StrUtil.isEmpty(article.getArticleThumbnail())) {
					article.setArticleThumbnail(ArticleThumbnailUtil.randomThumbnailUrl());
				}
				// 页面最后修改时间
				article.setArticleUpdatetime(DateUtil.date());
				articleService.update(article, null, null);
				// 添加日志
				logService.save(new Log(LogConstant.UPDATE_AN_PAGE, LogConstant.SUCCESS,
						ServletUtil.getClientIP(request), DateUtil.date()));
			}
		} catch (com.zou.blog.service.ArticleUrlConflictException e) {
			return new JsonResult(false, e.getMessage());
		} catch (Exception e) {
			log.error("添加或更新失败" + e.getMessage());
			return new JsonResult(MaydayEnums.ERROR.isFlag(), MaydayEnums.ERROR.getMessage());
		}
		return new JsonResult(MaydayEnums.PRESERVE_SUCCESS.isFlag(), MaydayEnums.PRESERVE_SUCCESS.getMessage());
	}

	/**
	 * 彻底删除页面
	 * 
	 * @param id
	 * @return
	 */
	@PostMapping(value = "/remove")
	public String remove(@RequestParam(value = "id") int id, HttpServletRequest request) {
		try {
			articleService.remove(id);
			// 添加日志
			logService.save(new Log(LogConstant.REMOVE_AN_PAGE, LogConstant.SUCCESS, ServletUtil.getClientIP(request),
					DateUtil.date()));
		} catch (Exception e) {
			log.error("删除文章失败" + e.getMessage());
		}
		return "redirect:/admin/page?status=0";
	}

	/**
	 * 修改页面
	 * 
	 * @param model
	 * @return
	 */
	@GetMapping(value = "/edit")
	public String editArticle(Model model, @RequestParam(value = "article_id") Integer article_id) {
		try {
			// 获取文章信息
			ArticleCustom articleCustom = articleService.findByArticleId(article_id);
			if (articleCustom == null) {
				throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Page not found");
			}
			model.addAttribute("articleCustom", articleCustom);
		} catch (ResponseStatusException e) {
			throw e;
		} catch (Exception e) {
			log.error("Failed to load page {}", article_id, e);
			throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to load page", e);
		}
		return "admin/admin_edit_page";
	}
}
