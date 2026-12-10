package com.zou.blog.web.controller.admin;

import java.util.HashMap;
import java.util.Map;

import javax.servlet.http.HttpServletRequest;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import com.zou.blog.model.domain.Article;
import com.zou.blog.model.domain.Log;
import com.zou.blog.model.domain.Menu;
import com.zou.blog.model.domain.Options;
import com.zou.blog.model.domain.Theme;
import com.zou.blog.model.domain.User;
import com.zou.blog.model.dto.JsonResult;
import com.zou.blog.model.dto.LogConstant;
import com.zou.blog.model.dto.MaydayConst;
import com.zou.blog.model.enums.ArticleStatus;
import com.zou.blog.model.enums.PostType;
import com.zou.blog.model.enums.ThemeStatus;
import com.zou.blog.service.ArticleService;
import com.zou.blog.service.MenuService;
import com.zou.blog.service.OptionsService;
import com.zou.blog.service.ThemeService;
import com.zou.blog.service.UserService;
import com.zou.blog.util.ArticleThumbnailUtil;
import com.zou.blog.util.PasswordHashUtil;
import com.youbenzi.mdtool.tool.MDTool;

import cn.hutool.core.date.DateUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.extra.servlet.ServletUtil;

@Controller
@RequestMapping(value = "/install")
public class InstallController extends BaseController{
	@Autowired
	private UserService userService;
	@Autowired
	private ArticleService articleService;
	@Autowired
	private MenuService menuService;
	@Autowired
	private OptionsService optionsService; 
	@Autowired
	private ThemeService themeService;
	@Autowired
	private PlatformTransactionManager transactionManager;
	@GetMapping
	public String install(Model model) {
		if(isInstalled()) {
			//已注册过
			model.addAttribute("isInstall", true);
		}else {
			//未注册
			model.addAttribute("isInstall", false);
		}
		return "admin/install";
	}

	/**
	 * 执行安装
	 * 
	 * @param blogName
	 *            博客标题
	 * @param blogUrl
	 *            博客地址
	 * @param emailUsername
	 *            电子邮箱
	 * @param userName
	 *            用户名
	 * @param userDisplayName
	 *            显示昵称
	 * @param nowPwd
	 *            登录密码
	 * @param confirmPwd
	 *            确认密码
	 * @return
	 */
	@PostMapping(value = "/execute")
	@ResponseBody
	public synchronized JsonResult execute(@RequestParam(value = "blogName") String blogName,
			@RequestParam(value = "blogUrl") String blogUrl,
			@RequestParam(value = "emailUsername") String emailUsername,
			@RequestParam(value = "userName") String userName,
			@RequestParam(value = "userDisplayName") String userDisplayName,
			@RequestParam(value = "nowPwd") String nowPwd, @RequestParam(value = "confirmPwd") String confirmPwd,HttpServletRequest request) {
		if(!StrUtil.equals(nowPwd, confirmPwd)) {
			return new JsonResult(false,"两次密码不一样，请重新输入！");
		}
		if (!PasswordHashUtil.isSupportedPassword(confirmPwd)) {
			return new JsonResult(false, "密码不能为空且不能超过72个UTF-8字节");
		}
		try {
			// Keep the first-install check and commit inside the singleton's lock.
			// Read persisted state: a configuration refresh must never reopen installation.
			Boolean installed = new TransactionTemplate(transactionManager).execute(status -> {
				if (isInstalled()) {
					return false;
				}
				try {
					installData(blogName, blogUrl, emailUsername, userName, userDisplayName, confirmPwd, request);
					return true;
				} catch (Exception exception) {
					throw new IllegalStateException("安装失败", exception);
				}
			});
			if (!Boolean.TRUE.equals(installed)) {
				return new JsonResult(false, "博客已安装，不能重复安装");
			}
			MaydayConst.replaceOptions(optionsService.selectMap());
			MaydayConst.replaceMenus(menuService.findMenus());
			MaydayConst.THEME_NAME = "pinghsu";
		} catch (Exception e) {
			log.error("安装失败", e);
			return new JsonResult(false, "系统错误");
		}
		return new JsonResult(true, "注册成功");
	}

	private boolean isInstalled() {
		User existingUser = userService.findUser();
		if (existingUser != null && existingUser.getUserId() != null) {
			return true;
		}
		for (Options option : optionsService.selectMap()) {
			if ("is_install".equals(option.getOptionName()) && "true".equals(option.getOptionValue())) {
				return true;
			}
		}
		return false;
	}

	private void installData(String blogName, String blogUrl, String emailUsername, String userName,
			String userDisplayName, String confirmPwd, HttpServletRequest request) throws Exception {
		//创建用户
		User user=new User();
		user.setUserDisplayName(userDisplayName);
		user.setUserPwd(PasswordHashUtil.encode(confirmPwd));
		user.setUserEmail(emailUsername);
		user.setUserName(userName);
		userService.save(user);
		
		//保存设置项
		Map<String, String> optionsMap=new HashMap<>();
		optionsMap.put("blog_name", blogName);
		optionsMap.put("blog_url", blogUrl);
		optionsMap.put("email_username", emailUsername);
		optionsMap.put("blog_start", DateUtil.format(DateUtil.date(), "yyyy-MM-dd"));
		optionsMap.put("attachment_location", "server");
		optionsMap.put("is_install", "true");
		optionsService.save(optionsMap);
		
		//第一篇文章
		Article article=new Article();
		article.setArticleTitle("Hello Mayday!");
		article.setArticleContentMd("# Hello Mayday!\n" +
                    "欢迎使用Mayday进行创作，删除这篇文章后赶紧开始吧。");
		article.setArticleContent(MDTool.markdown2Html(article.getArticleContentMd()));
		article.setArticleNewstime(DateUtil.date());
		article.setArticleStatus(ArticleStatus.PUBLISH.getStatus());
		article.setArticleSummary("欢迎使用Mayday进行创作，删除这篇文章后赶紧开始吧。");
		article.setArticleThumbnail(ArticleThumbnailUtil.randomThumbnailUrl());
		article.setArticleType(ThemeStatus.THEME_NOT_ENABLED.getValue());
		article.setArticlePost(PostType.POST_TYPE_POST.getValue());
		article.setArticleComment(ThemeStatus.THEME_NOT_ENABLED.getValue());
		article.setArticleUpdatetime(DateUtil.date());
		article.setArticleUrl("hello-mayday");
		articleService.save(article, null, null);
		
		// 添加日志
		logService.save(new Log(LogConstant.INSTALL_SUCCESS, LogConstant.SUCCESS,
				ServletUtil.getClientIP(request), DateUtil.date()));
		
		//添加菜单
		Menu menuIndex=new Menu();
		menuIndex.setMenuName("首页");
		menuIndex.setMenuUrl("/");
		menuIndex.setMenuTarget("_self");
		menuIndex.setMenuSort(1);
		menuService.save(menuIndex);
		Menu menuArchives=new Menu();
		menuArchives.setMenuName("归档");
		menuArchives.setMenuUrl("/archives");
		menuArchives.setMenuTarget("_self");
		menuArchives.setMenuSort(2);
		menuService.save(menuArchives);
		Menu menuLinks=new Menu();
		menuLinks.setMenuName("留言");
		menuLinks.setMenuUrl("/links");
		menuLinks.setMenuTarget("_self");
		menuLinks.setMenuSort(3);
		menuService.save(menuLinks);
        Menu friends = new Menu();
        friends.setMenuName("友链");
        friends.setMenuUrl("/friends");
        friends.setMenuTarget("_self");
        friends.setMenuSort(4);
        menuService.save(friends);
		
		//添加默认主题
		Theme theme=new Theme();
		theme.setThemeName("pinghsu");
		theme.setThemeDescribe("pinghsu");
		theme.setThemeImg("/static/img/pinghsu.jpg");
		theme.setCreateTime(DateUtil.date());
		theme.setThemeStatus(1);
		themeService.saveTheme(theme);
	}

}
