package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 三套主题的结构契约：新主题（纸墨、画报）每个页面都有自己的模板与样式；
 * 功能组件的 DOM 契约由 templates/components/ 里的共享片段保证，脚本只认这些 id；
 * 后台「外观 → 主题」里选择，后台与文章预览按主题挂样式。
 */
class BlogThemeContractTest {

    private static final Path RESOURCES = Paths.get("src/main/resources");
    private static final List<String> NEW_THEMES = Arrays.asList("paper", "pictorial", "bento", "galaxy", "firefly", "journal");
    private static final List<String> PAGES = Arrays.asList(
            "header", "footer", "index", "post", "links", "archives", "page-category", "page");
    private static final Pattern FRAGMENT_REF = Pattern.compile("~\\{(components|themes)/([\\w/-]+)\\s*::\\s*(\\w+)");

    @Test
    void everyNewThemeShipsEveryPageAndItsAssets() throws IOException {
        for (String theme : NEW_THEMES) {
            for (String page : PAGES) {
                assertThat(RESOURCES.resolve("templates/themes/" + theme + "/" + page + ".html"))
                        .as("%s 主题缺少 %s 模板", theme, page).exists();
            }
            for (String asset : new String[]{"static/css/themes/" + theme + "/theme.css",
                    "static/css/themes/" + theme + "/admin.css", "static/js/themes/" + theme + ".js"}) {
                assertThat(RESOURCES.resolve(asset)).as("%s 主题缺少 %s", theme, asset).exists();
            }
            String header = read("templates/themes/" + theme + "/header.html");
            // Thymeleaf 3.1 不再提供 #request / #session 等对象，用了会整页 500；当前路径由 BlogThemeModelAdvice 放进 currentPath
            for (String page : PAGES) {
                assertThat(read("templates/themes/" + theme + "/" + page + ".html"))
                        .as("%s/%s 不能用 #request 系列对象", theme, page).doesNotContain("#request", "#session", "#httpServletRequest");
            }
            assertThat(header).contains("currentPath");
            assertThat(header).contains("components/head :: meta", "components/head :: assets")
                    .contains("/css/themes/" + theme + "/theme.css").contains("/js/themes/" + theme + ".js");
            // 评论接口返回 render("post") + " :: commentList"，每套主题的文章页与留言板都要有这个片段
            assertThat(read("templates/themes/" + theme + "/post.html")).contains("th:fragment=\"commentList\"")
                    .contains("components/comments :: postCommentList");
            assertThat(read("templates/themes/" + theme + "/links.html")).contains("th:fragment=\"commentList\"")
                    .contains("components/comments :: guestbookCommentList");
        }
        assertThat(RESOURCES.resolve("static/css/themes/shared/components.css")).exists();
    }

    @Test
    void everyFragmentReferenceResolvesToADefinedFragment() throws IOException {
        Map<String, String> cache = new HashMap<>();
        for (String theme : NEW_THEMES) {
            for (String page : PAGES) {
                String template = "templates/themes/" + theme + "/" + page + ".html";
                Matcher m = FRAGMENT_REF.matcher(read(template));
                while (m.find()) {
                    String file = "templates/" + m.group(1) + "/" + m.group(2) + ".html";
                    String fragment = m.group(3);
                    String target = cache.computeIfAbsent(file, f -> {
                        try {
                            return read(f);
                        } catch (IOException e) {
                            return null;
                        }
                    });
                    assertThat(target).as("%s 引用了不存在的文件 %s", template, file).isNotNull();
                    assertThat(target).as("%s 引用了 %s 里不存在的片段 %s", template, file, fragment)
                            .containsPattern("th:fragment=\"" + fragment + "(\\(|\")");
                }
            }
        }
    }

    @Test
    void sharedComponentsKeepTheDomContractTheScriptsExpect() throws IOException {
        String comments = read("templates/components/comments.html");
        for (String id : new String[]{"comment-form", "comment-editable", "aaa", "QQ", "nickname", "avatar", "ccc",
                "comment-top", "comment-btn", "emoji-button", "emoji-panel", "ai-audit-toast", "audit-result-modal",
                "lightbox", "lightboxImg", "prevButton", "nextButton", "zoomIn", "zoomOut", "myiframe"}) {
            assertThat(comments).as("comments.html 缺少 #%s", id).contains("id=\"" + id + "\"");
        }
        assertThat(comments).contains("class=\"show-replies\"", "class=\"replies-container\"", "data-commentid=");
        String article = read("templates/components/article.html");
        for (String id : new String[]{"post-toc-left", "post-toc-list", "post-toc-label", "post-toc-progress-value",
                "shareBtn", "desktopShareBtn", "articleHref", "shareImageModal", "shareImageCanvas", "custom-alert",
                "alert-title", "alert-message", "alert-confirm", "aiChatWidget", "aiChatToggle", "aiChatWindow", "aiChatInput", "aiChatSendBtn"}) {
            assertThat(article).as("article.html 缺少 #%s", id).contains("id=\"" + id + "\"");
        }
        String chrome = read("templates/components/chrome.html");
        for (String id : new String[]{"search-overlay", "search-input-field", "search-clear-btn", "search-submit-btn",
                "blog-theme-toggle", "scroll-to-top-btn", "footer-weather", "home-weather", "quote-en", "quote-cn",
                "quote-play-btn", "span_dt_dt"}) {
            assertThat(chrome).as("chrome.html 缺少 #%s", id).contains("id=\"" + id + "\"");
        }
        String guestbook = read("templates/components/guestbook.html");
        for (String id : new String[]{"message-danmaku-wall", "message-danmaku-screen", "guestbook-video",
                "guestbook-video-buffer", "guestbook-video-status", "guestbook-video-auto", "guestbook-video-next"}) {
            assertThat(guestbook).as("guestbook.html 缺少 #%s", id).contains("id=\"" + id + "\"");
        }
        String home = read("templates/components/home.html");
        for (String id : new String[]{"home-mini-program-trigger", "home-mini-program-dialog", "home-project-extra",
                "home-project-toggle", "home-project-toggle-label", "side-quote-en", "side-quote-cn", "side-quote-play-btn",
                "side-love-time"}) {
            assertThat(home).as("home.html 缺少 #%s", id).contains("id=\"" + id + "\"");
        }
        // 「正在做」的展开/收起脚本找的是 .home-project-card 这个外壳，主题页面要自己包一层
        for (String theme : NEW_THEMES) {
            // 流萤把「正在做」放在右栏片段里（首页传 rightSide(true)）
            String where = "firefly".equals(theme) || "journal".equals(theme) ? "header" : "index";
            assertThat(read("templates/themes/" + theme + "/" + where + ".html")).contains("home-project-card");
        }
        // 每套主题的页面都要有 #header：文章页手机端顶栏隐藏脚本认它
        for (String theme : NEW_THEMES) {
            assertThat(read("templates/themes/" + theme + "/header.html")).contains("id=\"header\"");
        }
    }

    @Test
    void adminThemePageUnderAppearanceOffersEveryThemeWithPreviewLinks() throws IOException {
        String themes = read("templates/admin/admin_themes.html");
        for (String theme : Arrays.asList("pinghsu", "paper", "pictorial", "bento", "galaxy", "firefly", "journal")) {
            assertThat(themes).contains("name=\"blog_theme\" value=\"" + theme + "\"")
                    .contains("href=\"/?theme=" + theme + "\"");
        }
        // 主题切换只在「外观 → 主题」一处：博客设置里不再有外观页签
        assertThat(read("templates/admin/admin_options.html")).doesNotContain("name=\"blog_theme\"", "href=\"#appearance\"");
        String macros = read("templates/admin/module/macros.html");
        int appearance = macros.indexOf(">外观</span>");
        int system = macros.indexOf("<span>系统</span>");
        int themeItem = macros.indexOf("href=\"/admin/themes\"");
        assertThat(themeItem).as("主题入口要挂在外观菜单下").isGreaterThan(appearance).isLessThan(system);
        assertThat(macros.substring(themeItem, macros.indexOf("</li>", themeItem))).contains("主题");
        assertThat(read("templates/admin/module/macros.html")).contains("/css/themes/{t}/admin.css");
        assertThat(read("templates/admin/admin_login.html")).contains("/css/themes/{t}/admin.css");
        assertThat(read("templates/admin/part/article_preview.html")).contains("/css/themes/{t}/theme.css");
        assertThat(read("static/css/admin-responsive.css")).contains("skin-choice-swatches-paper", "skin-choice-swatches-pictorial", "skin-choice-swatches-bento", "skin-choice-swatches-galaxy", "skin-choice-swatches-firefly", "skin-choice-swatches-journal");
    }

    private static String read(String relative) throws IOException {
        return new String(Files.readAllBytes(RESOURCES.resolve(relative)), StandardCharsets.UTF_8);
    }
}
