package com.zou.blog.web.controller.admin;

import com.zou.blog.model.dto.JsonResult;
import com.zou.blog.service.AiCommentService;
import com.zou.blog.service.AiCommentTaskService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * AI评论管理控制器
 * 提供AI审核和回复的管理接口
 *
 * @author: AI Assistant
 * @date: 2026/03/19
 */
@Slf4j
@Controller
@RequestMapping("/admin/ai-comment")
public class AiCommentController extends BaseController {

    @Resource
    private AiCommentService aiCommentService;

    @Resource
    private AiCommentTaskService aiCommentTaskService;

    /**
     * 手动触发处理单条评论
     */
    @PostMapping("/process/{commentId}")
    @ResponseBody
    public ResponseEntity<JsonResult> processComment(@PathVariable Integer commentId) {
        try {
            aiCommentTaskService.asyncProcessComment(commentId);
            return ResponseEntity.ok(new JsonResult(true, "已提交后台处理，关闭页面不会中断，请稍后查看结果"));
        } catch (Exception e) {
            log.error("手动处理评论失败: commentId={}", commentId, e);
            return ResponseEntity.ok(new JsonResult(false, "处理失败: " + e.getMessage()));
        }
    }

    /**
     * 批量处理评论
     */
    @PostMapping("/batch-process")
    @ResponseBody
    public ResponseEntity<JsonResult> batchProcessComments(@RequestBody List<Integer> commentIds) {
        try {
            if (commentIds == null || commentIds.isEmpty()) {
                return ResponseEntity.ok(new JsonResult(false, "评论ID列表不能为空"));
            }

            aiCommentTaskService.asyncProcessComments(commentIds);
            return ResponseEntity.ok(new JsonResult(true, "批量处理任务已启动，共 " + commentIds.size() + " 条评论"));
        } catch (Exception e) {
            log.error("批量处理评论失败", e);
            return ResponseEntity.ok(new JsonResult(false, "批量处理失败: " + e.getMessage()));
        }
    }

    /**
     * 重新处理失败的评论
     */
    @PostMapping("/reprocess-failed")
    @ResponseBody
    public ResponseEntity<JsonResult> reprocessFailedComments() {
        try {
            aiCommentTaskService.reprocessFailedComments();
            return ResponseEntity.ok(new JsonResult(true, "重新处理任务已启动"));
        } catch (Exception e) {
            log.error("重新处理失败评论失败", e);
            return ResponseEntity.ok(new JsonResult(false, "重新处理失败: " + e.getMessage()));
        }
    }

    /**
     * 获取AI服务状态
     */
    @GetMapping("/status")
    @ResponseBody
    public ResponseEntity<JsonResult> getServiceStatus() {
        try {
            boolean available = aiCommentService.isServiceAvailable();
            long pendingCount = aiCommentTaskService.getPendingCount();
            long failedCount = aiCommentTaskService.getFailedCount();

            Map<String, Object> data = new HashMap<>();
            data.put("available", available);
            data.put("pendingCount", pendingCount);
            data.put("failedCount", failedCount);

            return ResponseEntity.ok(new JsonResult(true, "获取状态成功", data));
        } catch (Exception e) {
            log.error("获取AI服务状态失败", e);
            return ResponseEntity.ok(new JsonResult(false, "获取状态失败: " + e.getMessage()));
        }
    }

    /**
     * 获取待处理评论数量
     */
    @GetMapping("/pending-count")
    @ResponseBody
    public ResponseEntity<JsonResult> getPendingCount() {
        try {
            long count = aiCommentTaskService.getPendingCount();
            return ResponseEntity.ok(new JsonResult(true, "获取成功", count));
        } catch (Exception e) {
            log.error("获取待处理评论数量失败", e);
            return ResponseEntity.ok(new JsonResult(false, "获取失败: " + e.getMessage()));
        }
    }

    /**
     * 获取处理失败评论数量
     */
    @GetMapping("/failed-count")
    @ResponseBody
    public ResponseEntity<JsonResult> getFailedCount() {
        try {
            long count = aiCommentTaskService.getFailedCount();
            return ResponseEntity.ok(new JsonResult(true, "获取成功", count));
        } catch (Exception e) {
            log.error("获取失败评论数量失败", e);
            return ResponseEntity.ok(new JsonResult(false, "获取失败: " + e.getMessage()));
        }
    }

    /**
     * 测试AI服务连接
     */
    @GetMapping("/test-connection")
    @ResponseBody
    public ResponseEntity<JsonResult> testConnection() {
        try {
            boolean available = aiCommentService.isServiceAvailable();
            if (available) {
                return ResponseEntity.ok(new JsonResult(true, "AI服务连接正常"));
            } else {
                return ResponseEntity.ok(new JsonResult(false, "AI服务连接失败，请检查配置"));
            }
        } catch (Exception e) {
            log.error("测试AI服务连接失败", e);
            return ResponseEntity.ok(new JsonResult(false, "连接测试失败: " + e.getMessage()));
        }
    }
}
