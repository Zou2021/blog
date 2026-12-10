package com.zou.blog.web.controller.admin;

import com.zou.blog.model.dto.JsonResult;
import com.zou.blog.service.image.ArticleImageService;
import com.zou.blog.service.image.ImageDeleteVerifier;
import com.zou.blog.service.image.ImageLibraryService;
import com.zou.blog.service.image.ImageUploadException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.multipart.MultipartFile;

import javax.servlet.http.HttpSession;
import java.io.IOException;
import java.util.Collections;
import java.util.List;

/**
 * 附件管理：七牛 img/ 目录（文章正文图、评论头像、站点相册都在这里）。
 *
 * <p>取代原来列本地附件表的 /admin/attachment 页面（那张表的记录已清空，文件也早不在服务器上）。
 * 旧的 /admin/attachment/upload 等接口还被自建页面编辑器和头像选择器用着，保留不动。</p>
 */
@Slf4j
@Controller
@RequestMapping("/admin/image")
public class ImageLibraryController {

    private final ImageLibraryService libraryService;
    private final ArticleImageService imageService;
    private final ImageDeleteVerifier deleteVerifier;

    public ImageLibraryController(ImageLibraryService libraryService, ArticleImageService imageService,
                                  ImageDeleteVerifier deleteVerifier) {
        this.libraryService = libraryService;
        this.imageService = imageService;
        this.deleteVerifier = deleteVerifier;
    }

    @GetMapping
    public String library(Model model, HttpSession session,
            @RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="") String search,
            @RequestParam(defaultValue="all") String state) {
        ImageLibraryService.LibraryPage result;
        try { result=libraryService.page(search,state,page); }
        catch (ImageUploadException failed) { result=new ImageLibraryService.LibraryPage(); model.addAttribute("error",failed.getMessage()); }
        model.addAttribute("imageTotal", result.total);
        model.addAttribute("imagePage", result.page);
        model.addAttribute("imagePages",result.pages);
        model.addAttribute("search",search);
        model.addAttribute("state",state);
        List<ImageLibraryService.LibraryImage> slice=result.images;
        java.util.Map<String,String> versions=new java.util.HashMap<>();
        for(ImageLibraryService.LibraryImage image:slice) versions.put(image.getKey(),libraryService.referenceVersion(image));
        model.addAttribute("refVersions",versions);
        model.addAttribute("images", slice);
        model.addAttribute("totalMb", String.format(java.util.Locale.ROOT, "%.1f", result.bytes / 1024.0 / 1024.0));
        model.addAttribute("unusedCount", result.unused);
        model.addAttribute("deleteVerified", deleteVerifier.isVerified(session));
        return "admin/admin_image";
    }

    @PostMapping("/upload")
    @ResponseBody
    public JsonResult upload(@RequestParam("file") MultipartFile file) {
        try {
            String url = imageService.upload(file.getBytes());
            log.info("附件管理上传七牛: {} ({} 字节, 原文件名 {})", url, file.getSize(), file.getOriginalFilename());
            return new JsonResult(true, "上传成功", url);
        } catch (ImageUploadException e) {
            log.warn("附件管理上传失败: {}", e.getMessage(), e.getCause());
            return new JsonResult(false, e.getMessage());
        } catch (IOException e) {
            log.warn("读取上传的图片失败", e);
            return new JsonResult(false, "读取图片失败，请重试");
        }
    }

    /** 给 配置的邮箱发送删除验证码。验证一次，本次登录内有效。 */
    @PostMapping("/delete-code")
    @ResponseBody
    public JsonResult sendDeleteCode(HttpSession session) {
        try {
            ImageDeleteVerifier.SendResult result = deleteVerifier.send(session);
            if (result.isSent()) {
                log.info("已发送删除图片验证码到 {}", result.getEmail());
            }
            String message = result.isSent()
                    ? "验证码已发送到 " + result.getEmail() + "，5 分钟内有效"
                    : "验证码刚发过，请查收 " + result.getEmail() + "（" + result.getResendAfterSeconds() + " 秒后可重发）";
            return new JsonResult(true, message, result);
        } catch (ImageUploadException e) {
            log.warn("发送删除验证码失败: {}", e.getMessage(), e.getCause());
            return new JsonResult(false, e.getMessage());
        }
    }

    @PostMapping("/delete")
    @ResponseBody
    public JsonResult delete(@RequestParam("key") String key,
                             @RequestParam(value = "code", required = false) String code, @RequestParam("references") String references, HttpSession session) {
        try {
            deleteVerifier.verify(session, code);
            if (!java.util.Objects.equals(libraryService.referenceVersion(key), references)) throw new ImageUploadException("图片引用已变化，请刷新核对后再删除");
            libraryService.delete(key);
            log.info("附件管理删除七牛文件: {}", key);
            return new JsonResult(true, "已删除", Collections.singletonMap("verified", true));
        } catch (ImageUploadException e) {
            log.warn("删除七牛文件未执行: {} - {}", key, e.getMessage());
            return new JsonResult(false, e.getMessage());
        }
    }
}
