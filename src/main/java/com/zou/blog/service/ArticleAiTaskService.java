package com.zou.blog.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zou.blog.mapper.custom.ArticleAiTaskMapper;
import com.zou.blog.model.domain.ArticleAiTask;
import com.zou.blog.util.IpParseUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import javax.servlet.http.Cookie;
import javax.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;

/** Persist before dispatch. Polling, browser disconnects and request lifetimes never cancel generation. */
@Slf4j
@Service
public class ArticleAiTaskService {
    private final ArticleAiTaskMapper tasks;
    private final AiChatService ai;
    private final PublicAiGuard guard;
    private final ObjectMapper json;
    private final Executor executor;
    private final Set<String> active = ConcurrentHashMap.newKeySet();

    public ArticleAiTaskService(ArticleAiTaskMapper tasks,AiChatService ai,PublicAiGuard guard,
                                ObjectMapper json,@Qualifier("taskExecutor") Executor executor) {
        this.tasks=tasks;this.ai=ai;this.guard=guard;this.json=json;this.executor=executor;
    }

    public Map<String,Object> submit(Integer articleId,String question,List<Map<String,String>> history,
                                      String requestedId,HttpServletRequest request) throws Exception {
        String id=requestedId==null?UUID.randomUUID().toString().replace("-",""):requestedId;
        if(!id.matches("[a-f0-9]{32}"))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"请求编号无效");
        Map<String,Object> payload=new LinkedHashMap<>();payload.put("question",question);payload.put("history",history);
        ArticleAiTask task=new ArticleAiTask();task.setId(id);task.setArticleId(articleId);
        task.setOwnerKey(owner(request));task.setClientIp(IpParseUtil.getIpAddr(request));
        task.setRequestJson(json.writeValueAsString(payload));
        tasks.insertIfAbsent(task);
        ArticleAiTask saved=owned(id,request);
        if(!Objects.equals(articleId,saved.getArticleId())||!task.getRequestJson().equals(saved.getRequestJson()))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"这条请求已提交，请等待结果。");
        enqueue(id);
        return response(saved);
    }

    public Map<String,Object> status(String id,HttpServletRequest request) throws Exception {return response(owned(id,request));}

    private ArticleAiTask owned(String id,HttpServletRequest request) throws Exception {
        ArticleAiTask task=id!=null&&id.matches("[a-f0-9]{32}")?tasks.find(id):null;
        if(task==null||!owner(request).equals(task.getOwnerKey()))throw new ResponseStatusException(HttpStatus.NOT_FOUND,"未找到这条请求");
        return task;
    }

    private String owner(HttpServletRequest request) throws Exception {
        String client=null;
        if(request.getCookies()!=null)for(Cookie cookie:request.getCookies())if("blog_client_id".equals(cookie.getName()))client=cookie.getValue();
        if(client==null)throw new ResponseStatusException(HttpStatus.FORBIDDEN,"请刷新页面后重试");
        byte[] digest=MessageDigest.getInstance("SHA-256").digest(client.getBytes(StandardCharsets.UTF_8));
        StringBuilder value=new StringBuilder();for(byte b:digest)value.append(String.format("%02x",b&255));return value.toString();
    }

    private Map<String,Object> response(ArticleAiTask task) throws Exception {
        Map<String,Object> out=new LinkedHashMap<>();out.put("success",true);out.put("taskId",task.getId());out.put("status",task.getStatus());
        if(task.getResultJson()!=null)out.putAll(json.readValue(task.getResultJson(),new TypeReference<Map<String,Object>>(){}));
        return out;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void recover() {tasks.recoverAfterRestart();resume();}

    @Scheduled(fixedDelay=5000)
    public void resume() {for(String id:tasks.pending())enqueue(id);}

    private void enqueue(String id) {
        if(!active.add(id))return;
        try {executor.execute(()->{try {execute(id);}finally {active.remove(id);}});}
        catch(RejectedExecutionException busy){active.remove(id);log.info("文章助手任务留在队列中，等待调度");}
    }

    void execute(String id) {
        if(tasks.claim(id)!=1)return;
        ArticleAiTask task=tasks.find(id);Map<String,Object> result=new LinkedHashMap<>();
        try(com.total.ai.AiAdmission.Lease ignored=guard.articleExecution(task.getClientIp())) {
            Map<String,Object> input=json.readValue(task.getRequestJson(),new TypeReference<Map<String,Object>>(){});
            String answer=ai.answer(task.getArticleId(),(String)input.get("question"),
                    (List<Map<String,String>>)input.get("history"),units->guard.articleImage(task.getClientIp(),units));
            if (answer == null || answer.trim().isEmpty()) throw new ArticleAnswerException("暂时无法取得完整回答，请稍后重试。");
            result.put("success", true);
            result.put("answer", answer);
            result.put("articleId", task.getArticleId());
        } catch (ArticleAnswerException failure) {
            result.put("success", false);
            result.put("message", failure.getMessage());
        } catch(Exception error) {
            log.warn("文章助手任务 {} 未完成，异常类型 {}",id,error.getClass().getSimpleName());
            result.put("success",false);result.put("message",error instanceof ResponseStatusException?((ResponseStatusException)error).getReason():"上游暂未完成这次请求，请稍后重试。");
        }
        try {
            String encoded=json.writeValueAsString(result),status=Boolean.TRUE.equals(result.get("success"))?"DONE":"FAILED";
            while(!Thread.currentThread().isInterrupted()) {
                try {tasks.complete(id,status,encoded);return;}
                catch(org.springframework.dao.TransientDataAccessException unavailable) {
                    log.warn("文章助手任务 {} 已有结果，等待数据库恢复后保存",id);Thread.sleep(5000);
                }
            }
        } catch(InterruptedException cancelled){Thread.currentThread().interrupt();}
        catch(Exception failure){log.error("文章助手任务 {} 结果保存失败",id,failure);}
    }
}
