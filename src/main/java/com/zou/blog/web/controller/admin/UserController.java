package com.zou.blog.web.controller.admin;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpSession;

import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import com.github.pagehelper.PageInfo;
import com.zou.blog.model.domain.Attachment;
import com.zou.blog.model.domain.Log;
import com.zou.blog.model.domain.User;
import com.zou.blog.model.dto.JsonResult;
import com.zou.blog.model.dto.LogConstant;
import com.zou.blog.model.dto.MaydayConst;
import com.zou.blog.model.enums.MaydayEnums;
import com.zou.blog.service.AttachmentService;
import com.zou.blog.service.UserService;
import com.zou.blog.util.PasswordHashUtil;

import cn.hutool.core.date.DateUtil;
import cn.hutool.extra.servlet.ServletUtil;

@RequestMapping(value = "/admin/profile")
@Controller
public class UserController extends BaseController {

	@Autowired
	private UserService userService;
	@Autowired
	private AttachmentService attachmentService;

	/**
	 * 
	 * @param model
	 * @param session
	 * @return 返回个人资料页面
	 */
	@GetMapping
	public String profile(Model model, HttpSession session) {
		// 单用户
		User users = userService.findUser();
		model.addAttribute("user", users);
		return "admin/admin_user";
	}

	/**
	 * 所有附件
	 * 
	 * @param model
	 * @param page
	 * @param limit
	 * @return
	 */
	@GetMapping(value = "/openChoice/{id}")
	public String openChoice(Model model, @PathVariable String id,
			@RequestParam(value = "page", defaultValue = "1") int page,
			@RequestParam(value = "limit", defaultValue = "18") int limit) {
		PageInfo<Attachment> lists = attachmentService.getAttachment(page, limit);
		model.addAttribute("info", lists);
		model.addAttribute("id", id);
		return "admin/part/open_choice";
	}

	/**
	 * 
	 * @param user
	 * @return 修改个人资料结果
	 */
	@PostMapping(value = "updateProfile")
	@ResponseBody
	public JsonResult updateProfile(User user, HttpSession session) {
		try {
			User sessionUser = (User) session.getAttribute(MaydayConst.USER_SESSION_KEY);
			if (user == null || sessionUser == null || sessionUser.getUserId() == null) {
				return new JsonResult(false, "用户身份无效");
			}
			// Only the existing profile form's fields may be changed here. Password
			// and login-control fields belong to their authenticated workflows.
			User update = new User();
			update.setUserId(sessionUser.getUserId());
			update.setUserName(user.getUserName());
			update.setUserDisplayName(user.getUserDisplayName());
			update.setUserEmail(user.getUserEmail());
			update.setUserPortrait(user.getUserPortrait());
			update.setUserExplain(user.getUserExplain());
			userService.updateDatum(update);
			User refreshedUser = userService.findByUserName(update.getUserName() == null
					? sessionUser.getUserName() : update.getUserName());
			if (refreshedUser != null && sessionUser.getUserId().equals(refreshedUser.getUserId())) {
				session.setAttribute(MaydayConst.USER_SESSION_KEY, refreshedUser);
			}
		} catch (Exception e) {
			log.error("修改资料", e);
			return new JsonResult(MaydayEnums.ERROR.isFlag(), MaydayEnums.ERROR.getMessage());
		}
		return new JsonResult(MaydayEnums.PRESERVE_SUCCESS.isFlag(), MaydayEnums.PRESERVE_SUCCESS.getMessage());
	}

	/**
	 * 修改密码
	 * 
	 * @param formerlyPwd
	 *            原密码
	 * @param nowPwd
	 *            新密码
	 * @param confirmPwd
	 *            确认新密码
	 * @param userId
	 *            用户id
	 * @return
	 */
	@PostMapping(value = "updatePwd")
	@ResponseBody
	public JsonResult updatePwd(@RequestParam(value = "formerlyPwd") String formerlyPwd,
			@RequestParam(value = "nowPwd") String nowPwd, @RequestParam(value = "confirmPwd") String confirmPwd,
			@RequestParam(value = "userId") Integer userId,HttpServletRequest request) {
		if (StringUtils.isBlank(formerlyPwd) || StringUtils.isBlank(nowPwd) || StringUtils.isBlank(confirmPwd)) {
			return new JsonResult(MaydayEnums.OPERATION_ERROR.isFlag(), "请填写完整信息");
		}
		if (!nowPwd.equals(confirmPwd)) {
			return new JsonResult(MaydayEnums.OPERATION_ERROR.isFlag(), "两次密码不一样");
		}
		if (!PasswordHashUtil.isSupportedPassword(confirmPwd)) {
			return new JsonResult(false, "密码不能超过72个UTF-8字节");
		}
		try {
			User sessionUser = (User) request.getSession().getAttribute(MaydayConst.USER_SESSION_KEY);
			if (sessionUser == null || sessionUser.getUserId() == null || !sessionUser.getUserId().equals(userId)) {
				return new JsonResult(MaydayEnums.OPERATION_ERROR.isFlag(), "用户身份无效");
			}
			User user = userService.findByUserName(sessionUser.getUserName());
			if (user != null && userId.equals(user.getUserId())
					&& PasswordHashUtil.matches(formerlyPwd, user.getUserPwd())) {
				User updateUser = new User();
				updateUser.setUserId(userId);
				updateUser.setUserPwd(PasswordHashUtil.encode(confirmPwd));
				userService.updateDatum(updateUser);
				logService.save(new Log(LogConstant.UPDATE_PWD, LogConstant.LOGIN_SUCCES, ServletUtil.getClientIP(request),
						DateUtil.date()));
			} else {
				return new JsonResult(MaydayEnums.OPERATION_ERROR.isFlag(), "原密码错误");
			}
		} catch (Exception e) {
			log.error("修改密码",e);
			return new JsonResult(MaydayEnums.ERROR.isFlag(), "修改密码失败");
		}
		return new JsonResult(MaydayEnums.OPERATION_SUCCESS.isFlag(), "修改密码成功");
	}
}
