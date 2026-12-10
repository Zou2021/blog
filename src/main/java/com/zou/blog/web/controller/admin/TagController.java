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

import com.zou.blog.model.domain.Tag;
import com.zou.blog.service.TagService;
import com.zou.blog.service.TagValidationException;

@Controller
@RequestMapping(value = "/admin/tag")
public class TagController extends BaseController {
	@Autowired
	private TagService tagService;

	/**
	 * 跳转标签页面
	 * 
	 * @return
	 */
	@GetMapping
	public String tag(Model model) {
		List<Tag> lists = tagService.findTags();
		model.addAttribute("tags", lists);
		return "admin/admin_tag";
	}

	/**
	 * 进编辑页面
	 * 
	 * @param model
	 * @param tagId
	 * @return
	 */
	@GetMapping(value = "/edit")
	public String edit(Model model, @RequestParam(value = "tagId") int tagId) {
		Tag tag = tagService.findByTagId(tagId);
		List<Tag> lists = tagService.findTags();
		model.addAttribute("tags", lists);
		model.addAttribute("tag", tag);
		return "admin/admin_tag";
	}

	/**
	 * 保存 修改标签
	 * 
	 * @param tag
	 * @param model
	 * @return
	 */
	@PostMapping(value = "save")
	public String save(Tag tag, RedirectAttributes redirectAttributes) {
		try {
			if (tag.getTagId() == null) {
				tagService.save(tag);
				redirectAttributes.addFlashAttribute("message", "标签添加成功");
			} else {
				tagService.update(tag);
				redirectAttributes.addFlashAttribute("message", "标签修改成功");
			}
		} catch (TagValidationException e) {
			redirectAttributes.addFlashAttribute("error", e.getMessage());
		} catch (Exception e) {
			log.error("保存标签失败", e);
			redirectAttributes.addFlashAttribute("error", "标签保存失败，请稍后重试");
		}
		return "redirect:/admin/tag";
	}

	/**
	 * 删除
	 * 
	 * @param tagId
	 * @return
	 */
	@PostMapping(value = "remove")
	public String remove(@RequestParam(value = "tagId") int tagId) {
		try {
			tagService.remove(tagId);
		} catch (Exception e) {
			log.error(e.getMessage());
		}
		return "redirect:/admin/tag";
	}

}
