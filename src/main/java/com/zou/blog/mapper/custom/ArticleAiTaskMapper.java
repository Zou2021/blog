package com.zou.blog.mapper.custom;

import com.zou.blog.model.domain.ArticleAiTask;
import org.apache.ibatis.annotations.*;
import java.util.List;

@Mapper
public interface ArticleAiTaskMapper {
    @Insert("INSERT IGNORE INTO article_ai_task(task_id,owner_key,article_id,client_ip,request_json,status,created_at,updated_at) "
            + "VALUES(#{id},#{ownerKey},#{articleId},#{clientIp},#{requestJson},'PENDING',NOW(),NOW())")
    int insertIfAbsent(ArticleAiTask task);

    @Select("SELECT task_id AS id,owner_key AS ownerKey,article_id AS articleId,client_ip AS clientIp,"
            + "request_json AS requestJson,status,result_json AS resultJson FROM article_ai_task WHERE task_id=#{id}")
    ArticleAiTask find(@Param("id") String id);

    @Select("SELECT task_id FROM article_ai_task WHERE status='PENDING' ORDER BY created_at LIMIT 20")
    List<String> pending();

    @Update("UPDATE article_ai_task SET status='RUNNING',updated_at=NOW() WHERE task_id=#{id} AND status='PENDING'")
    int claim(@Param("id") String id);

    @Update("UPDATE article_ai_task SET status=#{status},result_json=#{result},updated_at=NOW() "
            + "WHERE task_id=#{id} AND status='RUNNING'")
    int complete(@Param("id") String id,@Param("status") String status,@Param("result") String result);

    @Update("UPDATE article_ai_task SET status='PENDING',updated_at=NOW() WHERE status='RUNNING'")
    int recoverAfterRestart();
}
