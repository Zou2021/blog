package com.zou.blog.web.controller.admin;

import com.zou.blog.model.dto.JsonResult;
import com.zou.blog.service.image.ArticleImageService;
import com.zou.blog.service.image.ImageUploadException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

/**
 * 文章编辑器粘贴 / 拖入图片后调用：传到七牛，回一个外链给编辑器插进正文。
 *
 * <p>不写附件表：图片只以 URL 的形式存在文章里，和原先手动传七牛再贴链接完全一样。
 * 自建页面编辑器仍走旧的 /admin/attachment/upload。</p>
 */
@Slf4j
@Controller
@RequestMapping("/admin/article")
public class ArticleImageController {

    private final ArticleImageService imageService;

    public ArticleImageController(ArticleImageService imageService) {
        this.imageService = imageService;
    }

    @PostMapping("/image")
    @ResponseBody
    public JsonResult upload(@RequestParam("file") MultipartFile file) {
        try {
            String url = imageService.upload(file.getBytes());
            log.info("文章图片已上传七牛: {} ({} 字节)", url, file.getSize());
            return new JsonResult(true, "上传成功", url);
        } catch (ImageUploadException e) {
            log.warn("文章图片上传失败: {}", e.getMessage(), e.getCause());
            return new JsonResult(false, e.getMessage());
        } catch (IOException e) {
            log.warn("读取上传的图片失败", e);
            return new JsonResult(false, "读取图片失败，请重试");
        }
    }
}
