package com.zou.blog.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.total.ai.OfficialAiClient;
import com.total.ai.OfficialAiProperties;
import com.zou.blog.config.AiCommentProperties;
import com.zou.blog.config.PreferredAiProperties;
import com.zou.blog.service.image.ArticleImageService;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Component;
import javax.annotation.PreDestroy;

/** Background-only clients. A browser disconnect or foreground budget must not discard their result. */
@Component
public class CommentAiProvider {
    private final AiCommentProperties comments;
    private final OfficialAiClient official;
    private final PreferredAiClient client;

    @org.springframework.beans.factory.annotation.Autowired
    public CommentAiProvider(AiCommentProperties comments, OfficialAiProperties officialSettings,
                             PreferredAiProperties preferredSettings, ObjectMapper mapper,
                             ArticleImageService images, LegacyImageClient legacyImages) {
        this(comments,officialSettings,preferredSettings,mapper,images);
        client.useLegacyImageClient(legacyImages);
    }

    public CommentAiProvider(AiCommentProperties comments, OfficialAiProperties officialSettings,
                             PreferredAiProperties preferredSettings, ObjectMapper mapper,
                             ArticleImageService images) {
        this.comments = comments;
        AiCommentProperties execution = executionProperties();
        OfficialAiProperties backgroundOfficial = new OfficialAiProperties();
        BeanUtils.copyProperties(officialSettings, backgroundOfficial);
        backgroundOfficial.setTextTimeoutMs(execution.getTimeout());
        backgroundOfficial.setImageTimeoutMs(imageBudget());
        official = new OfficialAiClient(backgroundOfficial);
        PreferredAiProperties backgroundPreferred = new PreferredAiProperties();
        BeanUtils.copyProperties(preferredSettings, backgroundPreferred);
        backgroundPreferred.setTextTimeoutMs(execution.getTimeout());
        backgroundPreferred.setImageTimeoutMs(imageBudget());
        backgroundPreferred.setReferenceImageTimeoutMs(imageBudget());
        client = new PreferredAiClient(backgroundPreferred, mapper, images, execution, true);
        client.useOfficialClient(official);
    }

    public PreferredAiClient client() { return client; }

    public AiCommentProperties executionProperties() {
        AiCommentProperties execution = new AiCommentProperties();
        BeanUtils.copyProperties(comments, execution);
        execution.setTimeout(bounded(comments.getBackgroundTextTimeoutMs()));
        execution.setImageTimeout(bounded(comments.getBackgroundTextTimeoutMs()));
        return execution;
    }

    private int imageBudget() { return bounded(comments.getBackgroundImageTimeoutMs()); }
    private static int bounded(int value) { return Math.max(1000, Math.min(600000, value)); }
    @PreDestroy public void close() { official.close(); }
}
