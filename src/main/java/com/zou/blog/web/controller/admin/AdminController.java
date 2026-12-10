package com.zou.blog.web.controller.admin;

import java.util.Date;
import java.util.Collections;
import java.util.List;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpSession;

import com.zou.blog.service.*;
import com.zou.blog.service.image.ImageDeleteVerifier;
import org.springframework.beans.factory.annotation.Autowired;
import com.zou.blog.security.AdminIpProtection;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import com.github.pagehelper.PageInfo;
import com.zou.blog.model.domain.ArticleCustom;
import com.zou.blog.model.domain.Link;
import com.zou.blog.model.domain.Log;
import com.zou.blog.model.domain.User;
import com.zou.blog.model.dto.JsonResult;
import com.zou.blog.model.dto.LogConstant;
import com.zou.blog.model.dto.MaydayConst;
import com.zou.blog.model.enums.PostType;
import com.zou.blog.util.PasswordHashUtil;

import cn.hutool.core.date.DateUnit;
import cn.hutool.core.date.DateUtil;
import cn.hutool.core.util.StrUtil;

@RequestMapping(value = "/admin")
@Controller
public class AdminController extends BaseController {
    @Resource
    private com.zou.blog.web.support.AdminReturnTarget adminReturnTarget;
    @Autowired
    private UserService userService;
    @Resource
    private HttpServletRequest request;
    @Autowired
    private ArticleService articleService;
    @Autowired
    private LinksService linksService;
    @Autowired
    private AttachmentService attachmentService;
    @Resource
    private CommentService commentService;
    @Resource
    private AdminIpProtection adminIpProtection;

    /**
     * 后台首页
     *
     * @return
     */
    @RequestMapping(value = {"", "index"})
    public String index(Model model) {
        // 查询已发布文章数
        Integer countPublish = articleService.countByStatus(null, PostType.POST_TYPE_POST.getValue());
        model.addAttribute("countPublish", countPublish);
        // 友链总数
        List<Link> lists = linksService.findLinks();
        model.addAttribute("countLinks", lists.size());
        // 附件总数
        int countAttachment = attachmentService.countAttachment().size();
        model.addAttribute("countAttachment", countAttachment);
        // 成立天数
        String blogStartOption = MaydayConst.OPTIONS.get("blog_start");
        Date blogStart = DateUtil.date();
        if (StrUtil.isNotBlank(blogStartOption)) {
            try {
                blogStart = DateUtil.parse(blogStartOption);
            } catch (Exception e) {
                log.warn("Invalid blog_start option [{}], using today instead", blogStartOption);
            }
        }
        model.addAttribute("establishDate", DateUtil.between(blogStart, DateUtil.date(), DateUnit.DAY));
        // 查询最新的文章
        ArticleCustom articleCustom = new ArticleCustom();
        articleCustom.setArticlePost(PostType.POST_TYPE_POST.getValue());
        PageInfo<ArticleCustom> pageInfo = articleService.findHomePageArticle(1, 5, articleCustom);
        model.addAttribute("articles", pageInfo.getList());
        // 查询最新的日志
        PageInfo<Log> info = logService.findLogs(1, 5);
        model.addAttribute("logs", info.getList());
        //根据文章id查询评论数
        long views = commentService.commentCount(1);
        model.addAttribute("commentCount", String.valueOf(views));
        return "admin/admin_index";
    }

    /**
     * 登录
     *
     * @param session
     * @return
     */
    @RequestMapping(value = "/login")
    public String login(HttpSession session, Model model,
                        @RequestParam(value = "returnTo", required = false) String returnTo) {
        String target = adminReturnTarget.resolve(returnTo);
        User user = (User) session.getAttribute(MaydayConst.USER_SESSION_KEY);
        if (user != null) {
            return "redirect:" + target;
        }
        model.addAttribute("adminReturnTo", target);
        return "admin/admin_login";
    }

    @GetMapping("/session/status")
    @ResponseBody
    public JsonResult sessionStatus() {
        return new JsonResult(true, "已登录", Collections.singletonMap("csrfToken",
                request.getSession(false).getAttribute(com.zou.blog.web.interceptor.CsrfInterceptor.TOKEN_SESSION_KEY)));
    }

    /**
     * 验证
     *
     * @param userName 用户名
     * @param userPwd  用户密码
     * @param session
     * @return
     */
    @PostMapping(value = "getLogin")
    @ResponseBody
    public JsonResult getLogin(@RequestParam(value = "userName") String userName,
                               @RequestParam(value = "userPwd") String userPwd, HttpSession session,
                               @RequestParam(value = "returnTo", required = false) String returnTo) {
        // 输入验证：检查用户名和密码不能为空
        if (StrUtil.isBlank(userName) || StrUtil.isBlank(userPwd)) {
            return new JsonResult(false, "用户名和密码不能为空");
        }
        // 输入验证：限制用户名长度，防止攻击
        if (userName.length() > 50 || !PasswordHashUtil.isSupportedPassword(userPwd)) {
            return new JsonResult(false, "输入参数过长");
        }
        try {
            String ip = AdminIpProtection.client(request);
            if (adminIpProtection.loginLocked(ip)) return new JsonResult(false, "此 IP 登录已锁定 24 小时");
            // 已注册用户
            User users = userService.findByUserName(userName);
            if (users != null && users.getUserId() == null) {
                return new JsonResult(false, "系统错误，请联系管理员");
            }
            // 验证用户名密码
            User user = users;
            // 修改最后登录时间
            if (user != null && PasswordHashUtil.matches(userPwd, user.getUserPwd())) {
                if (!adminIpProtection.authenticated(ip)) return new JsonResult(false, "此 IP 暂时无法登录");
                if (PasswordHashUtil.needsUpgrade(user.getUserPwd())) {
                    User upgradeUser = new User();
                    upgradeUser.setUserId(user.getUserId());
                    upgradeUser.setUserPwd(PasswordHashUtil.encode(userPwd));
                    userService.updateDatum(upgradeUser);
                    user.setUserPwd(upgradeUser.getUserPwd());
                }
                userService.updateLoginLastTime(DateUtil.date(), user.getUserId());
                request.changeSessionId();
                // 删除图片的邮箱验证只对一次登录有效，重新登录要重新验证
                ImageDeleteVerifier.resetOnLogin(request.getSession(true));
                request.getSession(true).setAttribute(MaydayConst.USER_SESSION_KEY, user);
                String clientIP = ip;
                if (!"0:0:0:0:0:0:0:1".equals(clientIP)) {
                    // 添加登录日志
                    logService.save(new Log(LogConstant.LOGIN, LogConstant.LOGIN_SUCCES, clientIP, DateUtil.date()));
                }
                log.info("用户 [{}] 登录成功，IP: {}", userName, clientIP);
                return new JsonResult(true, "登录成功", Collections.singletonMap(
                        "redirectUrl", adminReturnTarget.resolve(returnTo)));
            } else {
                if (adminIpProtection.failed(ip)) {
                    log.warn("后台登录失败达到 5 次，已锁定来源 IP: {}", ip);
                    return new JsonResult(false, "账号或密码错误已达 5 次，此 IP 暂停登录 24 小时");
                }
                // 添加失败日志
                logService.save(new Log(LogConstant.LOGIN, LogConstant.LOGIN_ERROR, ip,
                        DateUtil.date()));
                log.warn("后台登录失败，来源 IP: {}", ip);
                return new JsonResult(false, "用户名或密码不正确");
            }
        } catch (Exception e) {
            log.error("登录失败，系统错误！", e);
            return new JsonResult(false, "系统错误，请稍后重试");
        }
    }

    /**
     * 注销登录
     *
     * @param session
     * @return
     */
    @PostMapping("/exitLogon")
    public String exitLogon(HttpSession session) {
        session.invalidate();
        return "redirect:/admin/login";
    }

}
