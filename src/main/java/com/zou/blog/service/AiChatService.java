package com.zou.blog.service;

import java.util.List;
import java.util.Map;

/**
 * AI对话服务接口
 */
public interface AiChatService {

    /**
     * 基于文章内容进行对话
     *
     * @param articleId      文章ID
     * @param question       用户问题
     * @param history        对话历史
     * @return AI回答
     */
    String chat(Integer articleId, String question, List<Map<String, String>> history);

    default String chat(Integer articleId,String question,List<Map<String,String>> history,java.util.function.IntConsumer imageAdmission){return chat(articleId,question,history);}

    /**
     * 清空对话历史
     *
     * @param articleId 文章ID
     */
    void clearHistory(Integer articleId);

    String answer(Integer articleId, String question, List<Map<String, String>> history,
                  java.util.function.IntConsumer imageAdmission);
}
