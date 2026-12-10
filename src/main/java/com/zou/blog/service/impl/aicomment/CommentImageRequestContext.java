package com.zou.blog.service.impl.aicomment;

import com.zou.blog.model.domain.Comments;
import com.zou.blog.service.ExplicitImageRequest;
import java.util.List;
import java.util.ArrayList;
import java.util.Collections;
import com.zou.blog.service.CommentImageDataUrlResolver;

/** Current uploads take priority; history is limited to the direct reply chain. */
public final class CommentImageRequestContext {
    private final String description;
    private final String imageUrl;
    private final List<String> imageUrls;
    private CommentImageRequestContext(String description, String imageUrl) { this(description,Collections.singletonList(imageUrl)); }
    private CommentImageRequestContext(String description,List<String> images) { this.description=description;this.imageUrls=Collections.unmodifiableList(new ArrayList<>(images));this.imageUrl=images.isEmpty()?null:images.get(0); }
    public String getDescription() { return description; }
    public String getImageUrl() { return imageUrl; }
    public List<String> getImageUrls() { return imageUrls; }
    public static CommentImageRequestContext resolve(Comments current, List<CommentThreadContext.Entry> chain) {
        if (current == null) return null;
        List<String> uploaded=new ArrayList<>();
        for(String url:CommentImageDataUrlResolver.extractTrustedImageUrls(current.getContent(),4)) {
            if(CommentImageDataUrlResolver.isTrustedImageUrl(url))uploaded.add(url);
        }
        if (chain == null) chain = Collections.emptyList();
        List<String> references = uploaded;
        int imageIndex = -1;
        for (int i = chain.size() - 1; uploaded.isEmpty() && i >= 0; i--) {
            CommentThreadContext.Entry entry = chain.get(i);
            if (entry.replyPath && !entry.imageUrls.isEmpty()) {
                List<String> photos=new ArrayList<>();
                for(String url:entry.imageUrls)if(photos.size()<4&&(CommentImageDataUrlResolver.isTrustedImageUrl(url)))photos.add(url);
                if(!photos.isEmpty()){references=photos;imageIndex=i;break;}
            }
        }
        StringBuilder history = new StringBuilder();
        if (!uploaded.isEmpty()) {
            history.append("候选图片 1–").append(uploaded.size()).append("：本轮用户上传。\n");
        } else if (imageIndex >= 0) {
            CommentThreadContext.Entry candidate = chain.get(imageIndex);
            history.append("候选图片 1–").append(references.size()).append("：来自留言 ")
                    .append(candidate.commentId)
                    .append(imageIndex == chain.size() - 1 ? "（本轮直接回复的留言）。\n" : "（当前回复链上最近有图的祖先留言）。\n");
        }
        int first = imageIndex < 0 ? Math.max(0, chain.size() - 10) : Math.max(0, imageIndex - 8);
        for (int i = first; i < chain.size(); i++) {
            CommentThreadContext.Entry entry = chain.get(i);
            if (!entry.replyPath) continue;
            String text = ExplicitImageRequest.currentText(entry.content).trim();
            if (!text.isEmpty()) history.append(entry.assistant ? "助手" : "用户").append("留言 ")
                    .append(entry.commentId).append("：")
                    .append(text, 0, Math.min(4000, text.length())).append('\n');
        }
        if (references.isEmpty() && history.length() == 0) return null;
        int limit = 8000;
        String context = history.length() <= limit ? history.toString()
                : history.substring(0, 4000) + "\n…\n" + history.substring(history.length() - 3900);
        return new CommentImageRequestContext(context, references);
    }
}
