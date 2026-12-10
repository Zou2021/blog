package com.zou.blog.web.controller.front;

import com.zou.blog.util.IpParseUtil;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseBody;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 文章页的 AI 助手接口：按 IP 限频（每分钟 20 次），问题和历史裁到上限后交给 AiChatService；文章全文由服务端按 ID 读取。
 * 2026-10-13 从 IndexController 拆出（逻辑未改）。
 */
@Controller
public class ArticleAiChatController extends FrontPageController {
    @Resource private com.zou.blog.service.ArticleAiTaskService articleAiTasks;
    @Resource private com.zou.blog.service.PublicAiGuard publicAiGuard;
    private static final int AI_PUBLIC_RATE_LIMIT = 20;
    private static final int AI_PUBLIC_RATE_WINDOW_SECONDS = 60;
    private static final int MAX_AI_QUESTION_CHARS = 1000;
    private static final int MAX_AI_HISTORY_ITEMS = 10;
    private static final int MAX_AI_HISTORY_CONTENT_CHARS = 2000;

    /**
     * AI对话接口
     * 基于文章内容回答用户问题
     *
     * @param requestBody 包含articleId、question、history的请求体
     * @return AI回答结果
     */
    @PostMapping(value = "/api/ai-chat", produces = "application/json;charset=UTF-8")
    @ResponseBody
    public Map<String, Object> aiChat(@RequestBody Map<String, Object> requestBody,
                                      HttpServletRequest request) {
        Map<String, Object> result = new HashMap<>();

        try {
            publicAiGuard.verify(request);
            if (!allowApiRequest(request, "chat", AI_PUBLIC_RATE_LIMIT, AI_PUBLIC_RATE_WINDOW_SECONDS)) {
                return rateLimitResult();
            }
            Integer articleId = (Integer) requestBody.get("articleId");
            String question = (String) requestBody.get("question");
            List<Map<String, String>> history = (List<Map<String, String>>) requestBody.get("history");
            history = sanitizeHistory(history);
            if (articleId == null) {
                result.put("success", false);
                result.put("message", "文章ID不能为空");
                return result;
            }
            if (question != null && question.length() > MAX_AI_QUESTION_CHARS) {
                result.put("success", false);
                result.put("message", "问题过长");
                return result;
            }

            // 参数校验
            if (question == null || question.trim().isEmpty()) {
                result.put("success", false);
                result.put("message", "问题不能为空");
                return result;
            }

            return articleAiTasks.submit(articleId, question, history,
                    (String) requestBody.get("requestId"), request);

        } catch (org.springframework.web.server.ResponseStatusException security) {
            throw security;
        } catch (Exception e) {
            log.error("AI对话失败", e);
            result.put("success", false);
            result.put("message", "暂时无法完成对话，请稍后再试。");
        }

        return result;
    }

    @GetMapping(value="/api/ai-chat/tasks/{taskId}",produces="application/json;charset=UTF-8")
    @ResponseBody
    public Map<String,Object> taskStatus(@PathVariable String taskId,HttpServletRequest request) throws Exception {
        publicAiGuard.verify(request);
        return articleAiTasks.status(taskId,request);
    }

    private boolean allowApiRequest(HttpServletRequest request, String scope, int limit, int windowSeconds) {
        String ip = request == null ? "unknown" : IpParseUtil.getIpAddr(request);
        String cacheKey = "api-rate:" + scope;
        RateWindow window = cache.hget(cacheKey, ip);
        long now = System.currentTimeMillis();
        if (window == null || now - window.windowStart >= windowSeconds * 1000L) {
            window = new RateWindow(now, 1);
            cache.hset(cacheKey, ip, window, windowSeconds);
            return true;
        }
        if (window.count >= limit) {
            return false;
        }
        window.count++;
        cache.hset(cacheKey, ip, window, windowSeconds);
        return true;
    }

    private Map<String, Object> rateLimitResult() {
        Map<String, Object> result = new HashMap<>();
        result.put("success", false);
        result.put("message", "请求过于频繁，请稍后再试");
        return result;
    }

    private String trimToLimit(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() > maxLength ? trimmed.substring(0, maxLength) : trimmed;
    }

    private List<Map<String, String>> sanitizeHistory(List<Map<String, String>> history) {
        if (history == null || history.isEmpty()) {
            return history;
        }
        List<Map<String, String>> sanitized = new ArrayList<>();
        int start = Math.max(0, history.size() - MAX_AI_HISTORY_ITEMS);
        for (int i = start; i < history.size(); i++) {
            Map<String, String> item = history.get(i);
            if (item == null) {
                continue;
            }
            Map<String, String> cleanItem = new HashMap<>();
            cleanItem.put("role", trimToLimit(item.get("role"), 20));
            cleanItem.put("content", trimToLimit(item.get("content"), MAX_AI_HISTORY_CONTENT_CHARS));
            sanitized.add(cleanItem);
        }
        return sanitized;
    }

    private static class RateWindow {
        private final long windowStart;
        private int count;

        private RateWindow(long windowStart, int count) {
            this.windowStart = windowStart;
            this.count = count;
        }
    }
}
