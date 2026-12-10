package com.zou.blog.web.controller.admin;

import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.zou.blog.model.domain.Link;
import com.zou.blog.service.LinksService;
import com.zou.blog.service.FriendApplications;

import cn.hutool.core.util.StrUtil;

@Controller
@RequestMapping(value = "/admin/links")
public class LinksController extends BaseController {
	@Autowired
	private LinksService linksService;
    @Autowired
    private FriendApplications applications;

    @PostMapping("/review")
    public String review(@RequestParam int id, @RequestParam boolean approve, RedirectAttributes flash) {
        boolean processed = applications.review(id, approve);
        flash.addFlashAttribute("message", processed ? (approve ? "已通过申请，站点已收录。" : "已拒绝申请。") : "这条申请已处理。");
        return "redirect:/admin/links";
    }

	/**
	 * 跳转友情链接页面
	 * 
	 * @return
	 */
	@GetMapping
	public String links(Model model, @RequestParam(value = "keyword", required = false) String keyword) {
		List<Link> lists = linksService.findLinks(keyword);
		model.addAttribute("links", lists);
        model.addAttribute("applications", applications.pending());
		model.addAttribute("keyword", keyword);
		return "admin/admin_links";
	}

	/**
	 * 进编辑页面
	 * 
	 * @param model
	 * @param linkId
	 * @return
	 */
	@GetMapping(value = "/edit")
	public String linksEdit(Model model, @RequestParam(value = "linkId") int linkId,
			@RequestParam(value = "keyword", required = false) String keyword) {
		Link link = linksService.findByLinkId(linkId);
		List<Link> lists = linksService.findLinks(keyword);
		model.addAttribute("links", lists);
        model.addAttribute("applications", applications.pending());
		model.addAttribute("link", link);
		model.addAttribute("keyword", keyword);
		return "admin/admin_links";
	}

	/**
	 * 保存 修改友情链接
	 * 
	 * @param link
	 * @param model
	 * @return
	 */
	@PostMapping(value = "save")
	public String save(Link link, Model model, RedirectAttributes redirectAttributes) {
		try {
			normalizeLink(link);
			if (StrUtil.isBlank(link.getLinkName())) {
				redirectAttributes.addFlashAttribute("error", "网站名称不能为空");
				return "redirect:/admin/links";
			}
			if (StrUtil.isBlank(link.getLinkUrl())) {
				redirectAttributes.addFlashAttribute("error", "网址不能为空");
				return "redirect:/admin/links";
			}
			if (link.getLinkId() == null) {
				linksService.save(link);
				redirectAttributes.addFlashAttribute("message", "友链添加成功");
			} else {
				linksService.update(link);
				redirectAttributes.addFlashAttribute("message", "友链更新成功");
			}
		} catch (Exception e) {
			log.error("保存友情链接失败", e);
			redirectAttributes.addFlashAttribute("error", "保存失败，请稍后重试");
		}
		return "redirect:/admin/links";
	}

	/**
	 * 删除
	 * 
	 * @param linkId
	 * @return
	 */
	@PostMapping(value = "remove")
	public String remove(@RequestParam(value = "linkId") int linkId, RedirectAttributes redirectAttributes) {
		try {
			linksService.remove(linkId);
			redirectAttributes.addFlashAttribute("message", "友链删除成功");
		} catch (Exception e) {
			log.error("删除友情链接失败", e);
			redirectAttributes.addFlashAttribute("error", "删除失败，请稍后重试");
		}
		return "redirect:/admin/links";
	}

	private void normalizeLink(Link link) {
		link.setLinkName(trim(link.getLinkName()));
		link.setLinkUrl(normalizeUrl(link.getLinkUrl()));
		link.setLinkLogo(normalizeUrl(link.getLinkLogo()));
		link.setLinkDescribe(trim(link.getLinkDescribe()));
	}

	private String trim(String value) {
		return value == null ? null : value.trim();
	}

	private String normalizeUrl(String value) {
		String url = trim(value);
		if (StrUtil.isBlank(url)) {
			return url;
		}
		if (url.startsWith("//")) {
			return "https:" + url;
		}
		if (url.startsWith("/") || url.matches("(?i)^[a-z][a-z0-9+.-]*://.*")) {
			return url;
		}
		return "https://" + url;
	}

}
