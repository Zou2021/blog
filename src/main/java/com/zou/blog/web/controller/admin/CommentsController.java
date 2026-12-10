package com.zou.blog.web.controller.admin;

import cn.hutool.core.date.DateUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.domain.Log;
import com.zou.blog.model.dto.LogConstant;
import com.zou.blog.model.enums.CommentAuditStatus;
import com.zou.blog.service.CommentService;
import com.zou.blog.util.CommentAuditStatusCodec;
import com.zou.blog.util.IpParseUtil;
import com.zou.blog.service.AiCommentService;
import org.jsoup.Jsoup;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.ResponseBody;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import java.util.List;

/**
 * @author: 邹祥发
 * @date: 2022/7/14 09:01
 */

@Controller
@RequestMapping("/admin/comments")
public class CommentsController extends BaseController {

    @Resource
    private CommentService commentService;

    @Resource
    private AiCommentService aiCommentService;

    private static final String URL = "redirect:/admin/comments";

    /**
     * 评论列表，带分页和筛选功能
     */
    @GetMapping
    public String viewComments(Model model, @RequestParam(defaultValue = "1") Integer pageNum, @RequestParam(defaultValue = "10") Integer pageSize, @RequestParam(required = false) Integer status, @RequestParam(required = false) String keyword, @RequestParam(required = false) String sortOrder, @RequestParam(required = false) Integer commentId) {

        Page<Comments> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<Comments> queryWrapper = new LambdaQueryWrapper<>();
        if(commentId!=null&&commentId>0)queryWrapper.eq(Comments::getId,commentId);

        // 状态筛选 - 修复空值处理
        if (status != null && status >= 0) {
            queryWrapper.eq(Comments::getIsVisible, status);
        }

        // 排序筛选
        if ("sort_asc".equals(sortOrder)) {
            queryWrapper.orderByAsc(Comments::getSort);
        }
        if ("sort_desc".equals(sortOrder)) {
            queryWrapper.orderByDesc(Comments::getSort);
        }

        // 关键词搜索 - 修复空值处理
        if (StringUtils.hasText(keyword)) {
            queryWrapper.and(wrapper -> wrapper.like(Comments::getNickname, keyword).or().like(Comments::getContent, keyword).or().like(Comments::getIp, keyword));
        }

        // 默认按审核状态排序：待审核在前
        queryWrapper.orderByAsc(Comments::getIsVisible).orderByDesc(Comments::getCreateTime);

        // 修复分页查询
        IPage<Comments> commentPage = commentService.pageForAdmin(page, queryWrapper);

        // 为每个评论设置threadId，用于后台跳转链接
        if (commentPage.getRecords() != null) {
            for (Comments comment : commentPage.getRecords()) {
                // 审核细分状态与原因已在 commentService.pageForAdmin 抹掉 ip 之前解出
                if (comment.getAuditStatus() == null) {
                    CommentAuditStatus auditStatus =
                            CommentAuditStatusCodec.decode(
                                    comment.getIp(), comment.getIsVisible());
                    comment.setAuditStatus(auditStatus.getDetailCode());
                    comment.setAuditReason(
                            CommentAuditStatusCodec.extractReason(comment.getIp()));
                }
                // 如果是子评论，查找顶级父评论ID
                Integer parentId = comment.getParentId();
                if (parentId != null && parentId != -1) {
                    comment.setThreadId(commentService.findThreadId(comment.getId()));
                } else {
                    comment.setThreadId(comment.getId());
                }
            }
        }

        model.addAttribute("commentPage", commentPage);
        model.addAttribute("currentPage", pageNum);
        model.addAttribute("pageSize", pageSize);
        model.addAttribute("totalPages", commentPage.getPages());
        model.addAttribute("status", status);
        model.addAttribute("keyword", keyword != null ? keyword : ""); // 确保keyword不为null
        model.addAttribute("sortOrder", sortOrder != null ? sortOrder : ""); // 确保sortOrder不为null

        return "admin/admin_comments";
    }


    /**
     * 通过审核
     */
    @PostMapping(value = "/visible/{id}")
    public String visible(@PathVariable("id") Integer id, HttpServletRequest request) {
        try {
            if (commentService.updateAuditStatus(
                    id,
                    CommentAuditStatus.APPROVED,
                    null)) {
                // AI 审核失败时没给作者发过信（那时还没有结论），结论由这里给出，
                // 通知顺延到现在补发。
                aiCommentService.notifySubmitterAfterManualApproval(id);
                logService.save(new Log(LogConstant.REVIEW_COMMENT, LogConstant.SUCCESS,
                        IpParseUtil.getIpAddr(request), DateUtil.date()));
            } else {
                log.warn("人工通过评论失败，评论不存在或发生并发更新: commentId={}", id);
            }
        } catch (Exception e) {
            log.error("人工通过评论失败: commentId={}", id, e);
        }
        return URL;
    }

    /**
     * 删除评论
     */
    @PostMapping(value = "/remove/{id}")
    public ResponseEntity<Void> remove(@PathVariable("id") Integer id, HttpServletRequest request) {
        try {
            commentService.removeById(id);
            logService.save(new Log(LogConstant.DELETE_COMMENT, LogConstant.SUCCESS, IpParseUtil.getIpAddr(request), DateUtil.date()));
            return ResponseEntity.noContent().build();
        } catch (Exception e) {
            log.error(e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    /**
     * 屏蔽评论
     */
    @PostMapping(value = "/invisible/{id}")
    public String invisible(@PathVariable("id") Integer id, HttpServletRequest request) {
        try {
            if (commentService.updateAuditStatus(
                    id,
                    CommentAuditStatus.REJECTED,
                    null)) {
                logService.save(new Log(LogConstant.DISABLED_COMMENT, LogConstant.SUCCESS,
                        IpParseUtil.getIpAddr(request), DateUtil.date()));
            } else {
                log.warn("人工屏蔽评论失败，评论不存在或发生并发更新: commentId={}", id);
            }
        } catch (Exception e) {
            log.error("人工屏蔽评论失败: commentId={}", id, e);
        }
        return URL;
    }

    /**
     * 后台：查一条评论下的全部回复（含被屏蔽的），供删除前预览与整串删除。
     *
     * <p>前台不涉及任何删改，这个接口只在 /admin 下。</p>
     */
    @GetMapping(value = "/{id}/replies")
    @ResponseBody
    public ResponseEntity<?> replies(@PathVariable("id") Integer id) {
        if (id == null || id <= 0) {
            return ResponseEntity.badRequest().build();
        }
        List<Comments> descendants = commentService.findDescendants(id);
        List<Map<String, Object>> rows = new ArrayList<>(descendants.size());
        for (Comments c : descendants) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", c.getId());
            row.put("parentId", c.getParentId());
            row.put("nickname", c.getNickname());
            row.put("content", plainPreview(c.getContent()));
            row.put("createTime", c.getCreateTime());
            row.put("visible", c.getIsVisible());
            rows.add(row);
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("total", rows.size());
        body.put("replies", rows);
        return ResponseEntity.ok(body);
    }

    /** 回复预览只给后台看一眼，去标签、截断，避免把整段 HTML 塞进 JSON。 */
    private static String plainPreview(String html) {
        if (html == null || html.isEmpty()) {
            return "";
        }
        String text = Jsoup.parse(html).text().trim();
        return text.length() > 80 ? text.substring(0, 80) + "…" : text;
    }

    /**
     * 批量操作
     */
    @PostMapping(value = "/batchOperation")
    public ResponseEntity<?> batchOperation(@RequestParam("ids[]") List<Integer> ids, @RequestParam("operation") String operation, HttpServletRequest request) {
        try {
            if (ids == null || ids.isEmpty()) {
                return ResponseEntity.badRequest().build();
            }

            if ("delete".equals(operation)) {
                // 删父不删子会留下前台既展不开、也定位不到的孤儿回复。
                // 这里先查一遍，好把"还差哪些回复"原样告诉前端；
                // 服务层还有一道兜底校验，任何调用方都绕不过去。
                List<Comments> blocking = commentService.findRepliesBlockingDelete(ids);
                if (!blocking.isEmpty()) {
                    Map<String, Object> body = new LinkedHashMap<>();
                    body.put("code", "REPLIES_EXIST");
                    body.put("count", blocking.size());
                    body.put("message", "选中的评论下还有 " + blocking.size()
                            + " 条回复，需要连同回复一起删除");
                    body.put("replyIds", blocking.stream()
                            .map(Comments::getId).collect(Collectors.toList()));
                    return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
                }
                commentService.removeBatchByIds(ids);
                logService.save(new Log(LogConstant.DELETE_COMMENT, LogConstant.SUCCESS, IpParseUtil.getIpAddr(request), DateUtil.date()));
            } else if ("visible".equals(operation)) {
                int updated = commentService.updateAuditStatus(
                        ids,
                        CommentAuditStatus.APPROVED,
                        null);
                if (updated == 0) {
                    return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
                }
                ids.forEach(aiCommentService::notifySubmitterAfterManualApproval);
                logService.save(new Log(LogConstant.REVIEW_COMMENT, LogConstant.SUCCESS, IpParseUtil.getIpAddr(request), DateUtil.date()));
            } else if ("invisible".equals(operation)) {
                int updated = commentService.updateAuditStatus(
                        ids,
                        CommentAuditStatus.REJECTED,
                        null);
                if (updated == 0) {
                    return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
                }
                logService.save(new Log(LogConstant.DISABLED_COMMENT, LogConstant.SUCCESS, IpParseUtil.getIpAddr(request), DateUtil.date()));
            } else {
                return ResponseEntity.badRequest().build();
            }

            return ResponseEntity.ok().build();
        } catch (Exception e) {
            log.error("批量评论操作失败: operation={}, ids={}", operation, ids, e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    @PostMapping("/updateSort")
    @ResponseBody
    public ResponseEntity<Void> updateCommentSort(@RequestParam Integer id,
                                                  @RequestParam Integer sort,
                                                  HttpServletRequest request) {
        try {
            if (!commentService.updateSort(id, sort)) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
            }

            logService.save(new Log(LogConstant.EDIT_SORT, LogConstant.SUCCESS, IpParseUtil.getIpAddr(request), DateUtil.date()));

            return ResponseEntity.ok().build();
        } catch (Exception e) {
            log.error("更新评论排序失败: commentId={}, sort={}", id, sort, e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }
}
