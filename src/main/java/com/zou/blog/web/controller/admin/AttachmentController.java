package com.zou.blog.web.controller.admin;

import cn.hutool.core.date.DateUtil;
import cn.hutool.extra.servlet.ServletUtil;
import com.github.pagehelper.PageInfo;
import com.zou.blog.model.domain.Attachment;
import com.zou.blog.model.domain.Log;
import com.zou.blog.model.dto.JsonResult;
import com.zou.blog.model.dto.LogConstant;
import com.zou.blog.model.enums.MaydayEnums;
import com.zou.blog.service.AttachmentService;
import com.zou.blog.util.MaydayUtil;
import net.coobird.thumbnailator.Thumbnails;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import javax.servlet.http.HttpServletRequest;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Date;

@RequestMapping(value = "/admin/attachment")
@Controller
public class AttachmentController extends BaseController {
	@Autowired
	private AttachmentService attachmentService;

	/**
	 * 附件管理已改为直接管理七牛 img/ 目录（ImageLibraryController）。
	 * 这张本地附件表的记录已清空，文件也早不在服务器上；旧地址跳过去，别留两个入口。
	 */
	@GetMapping
	public String attachment() {
		return "redirect:/admin/image";
	}

	/**
	 * 上传附件
	 *
	 * @param file
	 * @param request
	 * @return
	 */
	@PostMapping(value="/upload")
	@ResponseBody
	public JsonResult upload(@RequestParam(value = "file") MultipartFile file, HttpServletRequest request) {
		return uploadAttachment(file, request);
	}

	/**
	 * 删除附件
	 *
	 * @param id
	 * @return
	 */
	@PostMapping(value = "deleteAttachment")
	@ResponseBody
	public JsonResult deleteAttachment(@RequestParam(value = "id") int id, HttpServletRequest request) {
		Attachment attachment = attachmentService.findById(id);
		if (attachment == null) {
			return new JsonResult(false, "附件不存在");
		}
		try {
			// Resolve and validate both paths before deleting either file. Missing
			// originals/thumbnails are normal when retrying an interrupted deletion.
			Path original = attachmentPath(attachment.getPicturePath());
			Path thumbnail = attachment.getPictureSmallPath() == null
					|| attachment.getPictureSmallPath().trim().isEmpty() ? null
					: attachmentPath(attachment.getPictureSmallPath());
			if (thumbnail != null) Files.deleteIfExists(thumbnail);
			Files.deleteIfExists(original);
			attachmentService.deleteAttachment(id);
			recordAttachmentLog(LogConstant.DELETE_ATTACHMENT, LogConstant.DELETE_SUCCESS, request);
		} catch (Exception e) {
			log.error("删除文件" + attachment.getPictureName() + "失败");
			return new JsonResult(MaydayEnums.ERROR.isFlag(), MaydayEnums.ERROR.getMessage());
		}
		return new JsonResult(MaydayEnums.OPERATION_SUCCESS.isFlag(), MaydayEnums.OPERATION_SUCCESS.getMessage());
	}

	/**
	 * 上传功能
	 *
	 * @param file
	 * @param request
	 * @return
	 */
	public JsonResult uploadAttachment(@RequestParam(value = "file") MultipartFile file, HttpServletRequest request) {
		String uploadedPath = null;
		Path originalFile = null;
		Path thumbnailFile = null;
		boolean saved = false;
		if (file != null && !file.isEmpty()) {
			try {
				// 获取用户目录
				String userPath = System.getProperties().getProperty("user.home") + "/mayday/";
				// 保存目录
				StringBuffer hold = new StringBuffer("upload/");
				// 获取时间，以年月创建目录
				Date date = DateUtil.date();
				hold.append(DateUtil.thisYear()).append("/").append(DateUtil.thisMonth() + 1).append("/");
				File mediaPath = new File(userPath, hold.toString());
				// 如果没有该目录则创建
				Files.createDirectories(mediaPath.toPath());
				log.info("上传文件路径: {}", mediaPath);
				
				// 安全验证：检查文件类型
				String originalFilename = file.getOriginalFilename();
				if (originalFilename == null || originalFilename.isEmpty()) {
					return new JsonResult(false, "文件名不能为空");
				}
				
				// 获取文件后缀并验证
				String fileSuffix = originalFilename.substring(originalFilename.lastIndexOf(".") + 1).toLowerCase(java.util.Locale.ROOT);
				// 允许的图片格式白名单（Java 8兼容）
				java.util.Set<String> allowedExtensions = new java.util.HashSet<>(java.util.Arrays.asList("jpg", "jpeg", "png", "gif", "webp", "bmp"));
				if (!allowedExtensions.contains(fileSuffix)) {
					return new JsonResult(false, "不支持的文件格式，仅允许上传图片文件");
				}
				
				// 安全验证：检查MIME类型
				String contentType = file.getContentType();
				if (contentType == null || !contentType.startsWith("image/")) {
					return new JsonResult(false, "文件类型不正确");
				}
				
				// 安全生成文件名：使用UUID避免文件名冲突和路径遍历
				String nameSuffix = cn.hutool.core.util.IdUtil.simpleUUID() + DateUtil.format(DateUtil.date(), "yyyyMMddHHmmss");
				// 上传文件名加后缀
				String fileName = nameSuffix + "." + fileSuffix;

				// 转存文件
				originalFile = attachmentPath("/" + hold + fileName);
				thumbnailFile = attachmentPath("/" + hold + nameSuffix + "_small." + fileSuffix);
				file.transferTo(originalFile.toFile());

				// 原图片路径
				StringBuffer originalPath = new StringBuffer();
				originalPath.append(mediaPath.getAbsolutePath()).append("/").append(fileName);
				// 压缩图片路径
				StringBuffer compressPath = new StringBuffer();
				compressPath.append(mediaPath.getAbsolutePath()).append("/").append(nameSuffix).append("_small.")
						.append(fileSuffix);
				// 压缩图片
				Thumbnails.of(originalPath.toString()).size(256, 256).keepAspectRatio(false).toFile(compressPath.toString());
				// 原图数据库路径
				StringBuffer originalDataPath = new StringBuffer();
				originalDataPath.append("/").append(hold).append(fileName);
				uploadedPath = originalDataPath.toString();
				// 压缩图数据库路径
				StringBuffer compressDataPath = new StringBuffer();
				compressDataPath.append("/").append(hold).append(nameSuffix).append("_small.").append(fileSuffix);
				// 添加数据库
				Attachment attachment = new Attachment();
				attachment.setPictureName(fileName);
				attachment.setPicturePath(originalDataPath.toString());
				attachment.setPictureType(file.getContentType());
				attachment.setPictureCreateDate(date);
				attachment.setPictureSuffix(new StringBuffer().append(".").append(fileSuffix).toString());
				attachment.setPictureSmallPath(compressDataPath.toString());
				attachment.setPictureWh(MaydayUtil.getImageWh(new File(mediaPath.toString() + "/" + fileName)));
				attachment.setPictureSize(MaydayUtil.parseSize(new File(mediaPath.toString() + "/" + fileName).length()));
				attachmentService.save(attachment);
				saved = true;
				recordAttachmentLog(LogConstant.UPLOAD_ATTACHMENT, LogConstant.UPLOAD_SUCCESS, request);
			} catch (Exception e) {
				log.error("上传附件错误" + e.getMessage());
				return new JsonResult(false, "系统未知错误");
			} finally {
				if (!saved) {
					deleteFailedUpload(thumbnailFile);
					deleteFailedUpload(originalFile);
				}
			}
		} else {
			return new JsonResult(false, "文件不能为空");
		}
		return new JsonResult(true, "上传成功", uploadedPath);
	}

	private Path attachmentPath(String storedPath) throws IOException {
		if (storedPath == null || !storedPath.startsWith("/upload/")
				|| storedPath.indexOf('\\') >= 0 || storedPath.indexOf('\0') >= 0) {
			throw new IOException("Invalid attachment path");
		}
		File base = new File(System.getProperty("user.home"), "mayday").getCanonicalFile();
		Path root = new File(base, "upload").getCanonicalFile().toPath();
		Path target = new File(base, storedPath.substring(1)).getCanonicalFile().toPath();
		if (!root.startsWith(base.toPath()) || !target.startsWith(root) || target.equals(root)
				|| (Files.exists(target, LinkOption.NOFOLLOW_LINKS)
				&& !Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS))) {
			throw new IOException("Attachment path is outside the upload directory or is not a file");
		}
		return target;
	}

	private void deleteFailedUpload(Path file) {
		if (file == null) return;
		try { Files.deleteIfExists(file); }
		catch (IOException failure) { log.warn("清理失败上传文件时发生错误", failure); }
	}

	private void recordAttachmentLog(String type, String message, HttpServletRequest request) {
		try { logService.save(new Log(type, message, ServletUtil.getClientIP(request), DateUtil.date())); }
		catch (Exception failure) { log.warn("附件操作已完成，但操作日志保存失败", failure); }
	}

	/**
	 * 附件详情
	 *
	 * @param model
	 * @param id
	 * @return
	 */
	@GetMapping(value = "viewDetails/{id}")
	public String viewDetails(Model model, @PathVariable int id) {
		Attachment attachment = attachmentService.findById(id);
		if (attachment == null) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Attachment not found");
		}
		model.addAttribute("attachment", attachment);
		return "admin/part/view_details";
	}

}
