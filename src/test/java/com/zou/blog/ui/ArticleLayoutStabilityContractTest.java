package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 2026-09-24 实测的几处页面“动来动去”和白花流量，锁住修法别被改回去。
 */
class ArticleLayoutStabilityContractTest {

    @Test
    void readingPositionCompensationIsInstantNotAnimated() throws IOException {
        // html/body 都声明了 scroll-behavior: smooth，直接给 scrollTop 赋值也会变成动画：
        // 代码块折叠时正文先被甩出 4000px 再用 1.1 秒滑回（CLS 0.35）。
        String mermaid = TemplateResources.read("static/js/article-mermaid.js");
        String codeBlocks = TemplateResources.read("static/js/article-code-blocks.js");
        for (String js : new String[]{mermaid, codeBlocks}) {
            int auto = js.indexOf("scrollBehavior = 'auto'");
            int write = js.indexOf("scrollTop +=", auto);
            assertTrue(auto >= 0 && write > auto, "补偿前必须临时关掉平滑滚动");
            assertTrue(js.indexOf("scrollBehavior = previous", write) > write, "补偿后要还原");
        }
    }

    @Test
    void plainCodeBlocksFoldBeforeMermaidInsteadOfAfterIt() throws IOException {
        // 原来等 Mermaid 全部画完才折叠长代码，读者这时已经在往下读，正文上方一下少几千像素。
        String codeBlocks = TemplateResources.read("static/js/article-code-blocks.js");
        int early = codeBlocks.indexOf("processCodeBlocks(document, window.isExplicitMermaidCode)");
        int mermaid = codeBlocks.indexOf("mermaidRender(document)", early);
        assertTrue(early >= 0 && mermaid > early, "普通代码块应在 Mermaid 之前折叠，并跳过 Mermaid 源码块");
        assertTrue(TemplateResources.read("static/js/article-mermaid.js")
                        .contains("window.isExplicitMermaidCode = function (code)"),
                "跳过哪些块要用 Mermaid 模块自己的判定，不另写一套");
    }

    @Test
    void aiChatHistoryRendersAfterDeferredMarkedHasRun() throws IOException {
        // marked.min.js 是 defer 加载的；在它执行之前渲染历史消息只能退回纯文本，
        // 刷新后 AI 回复的 Markdown 格式全丢（2026-09-24 用户报）。
        String post = TemplateResources.read("templates/themes/pinghsu/post.html");
        assertTrue(post.contains("document.addEventListener('DOMContentLoaded', loadChatHistory, {once: true})"),
                "历史消息应等 DOMContentLoaded（defer 脚本已执行）再渲染");
        assertFalse(post.contains("function init() {\n            loadChatHistory();"),
                "init 不能同步渲染历史消息");
    }

    @Test
    void firstHomeCoverIsTheLcpImageAndLoadsEagerly() throws IOException {
        String home = TemplateResources.read("templates/themes/pinghsu/index.html");
        assertTrue(home.contains("fetchpriority=${articleStat.first ? 'high' : null}"),
                "第一张封面应高优先级加载");
        assertTrue(home.contains("loading=${articleStat.first ? 'eager' : 'lazy'}"),
                "只有第一张封面不懒加载");
    }

    @Test
    void musicPlayerDoesNotPrefetchAudioOnEveryPage() throws IOException {
        String player = TemplateResources.read("static/js/blog-music-player.js");
        assertTrue(player.contains("audio.preload = \"none\""), "点播放才加载音频");
        assertFalse(player.contains("audio.preload = \"metadata\""));
        // 显式 audio.load() 会让 Chrome 无视 preload="none" 立刻去取音频
        assertFalse(player.contains("audio.load();"), "换曲只换 src，不要显式 load()");
    }

    @Test
    void lovePagePhotosUseQiniuThumbnailsNotOriginals() throws IOException {
        // 相册原图 1~1.8 MB/张，31 张共 24 MB，而页面上最大只显示到 600×400
        String page = TemplateResources.read("templates/themes/pinghsu/zxf-hq.html");
        Matcher photo = Pattern.compile("https://media\\.example\\.com/img/zxf-hq/[^\"]+").matcher(page);
        int count = 0;
        while (photo.find()) {
            count++;
            assertTrue(photo.group().contains("?imageMogr2/thumbnail/")
                            && photo.group().endsWith("/ignore-error/1"),
                    "应走七牛缩略图并保留 ignore-error/1：" + photo.group());
        }
        assertEquals(31, count);
    }
}
