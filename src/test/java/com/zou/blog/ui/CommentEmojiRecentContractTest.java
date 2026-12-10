package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 表情面板的「最近用过」：主输入框（comment-main-editor.js）和回复弹窗（comment-core.js）都要接上，文章页、留言板共用。
 */
class CommentEmojiRecentContractTest {

    @Test
    void bothPagesLoadTheSharedModuleBeforeTheirPanels() throws IOException {
        // 两页（含旧主题）的评论脚本清单都在 components/comments.html 的片段里
        for (String page : new String[]{"post", "links"}) {
            String html = TemplateResources.read("templates/themes/pinghsu/" + page + ".html");
            int module = html.indexOf("<script th:src=\"@{/js/comment-emoji-recent.js}\"></script>");
            assertThat(module).as(page).isPositive();
            for (String panel : new String[]{"/js/comment-core.js", "/js/comment-main-editor.js"}) {
                assertThat(html.indexOf(panel)).as(page + " " + panel).isGreaterThan(module);
            }
        }
    }

    @Test
    void mainPanelsRefreshOnOpenAndRememberEverySelection() throws IOException {
        for (String script : new String[]{"comment-main-editor.js"}) {
            String source = read("static/js/" + script);
            assertThat(source).as(script)
                    .contains("window.CommentEmojiRecent.render(emojiPanel, emojiFileNames")
                    .contains("renderRecentEmojis();")
                    .contains("window.CommentEmojiRecent.remember(emojiName);");
        }
    }

    @Test
    void replyPanelsPutRecentEmojisFirstAndRememberSelections() throws IOException {
        for (String script : new String[]{"comment-core.js"}) {
            String source = read("static/js/" + script);
            assertThat(source).as(script)
                    .contains("window.CommentEmojiRecent.markup(emojiFileNames, emojiItemHtml)")
                    .contains("${recentEmojiHtml}${emojiGridHtml}")
                    .contains("window.CommentEmojiRecent.remember(emojiName);");
        }
    }

    @Test
    void storageFailuresAreSwallowed() throws IOException {
        String module = read("static/js/comment-emoji-recent.js");
        assertThat(module).contains("var LIMIT = 14;");
        // 隐私模式下 localStorage 读写会抛错，两处都要兜住
        assertThat(module.split("catch \\(ignored\\)", -1)).hasSize(3);
    }

    private static String read(String path) throws IOException {
        return new String(Files.readAllBytes(Paths.get("src/main/resources", path)), StandardCharsets.UTF_8);
    }
}
