package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HomeMiniProgramContractTest {

    @Test
    void cookingStepsAndCardLedgerAreTheThreeVisibleProjects() throws IOException {
        String template = readResource("templates/themes/pinghsu/index.html");

        int helper = template.indexOf("<b>炊想</b>");
        int tongyi = template.indexOf("<b>通意千应</b>");
        int douyinSpark = template.indexOf("<b>抖音续火花</b>");
        int zjh = template.indexOf("<b>金叶炸金花</b>");
        int extra = template.indexOf("id=\"home-project-extra\"");
        int steps = template.indexOf("<b>VX步数助手</b>");
        int cardLedger = template.indexOf("<b>打牌记账</b>");
        int qzone = template.indexOf("<b>QQ空间时光库</b>");
        int qiqi = template.indexOf("<b>站点成员专属</b>");
        int resume = template.indexOf("<b>个人简历</b>");
        int fireworks = template.indexOf("<b>新年烟花</b>");
        int zxfHq = template.indexOf("<b>一千天纪念日</b>");
        // 默认露出三个项目；个人简历顺延到「查看全部」的第一位。
        assertTrue(helper >= 0 && helper < steps && steps < cardLedger && cardLedger < extra);
        assertTrue(extra < resume && resume < tongyi && tongyi < douyinSpark && douyinSpark < qzone && qzone < zjh && zjh < qiqi
                && qiqi < fireworks && fireworks < zxfHq);
        String defaultProjects = template.substring(template.indexOf("<div class=\"home-project-list\">"), extra);
        assertEquals(3, countOccurrences(defaultProjects, "class=\"home-project-item"));
        // 链接名称直接取卡片上的字：以前的 aria-label「打开VX步数助手」和显示的「VX步数助手 + 简介」对不上（Lighthouse label-content-name-mismatch）
        assertFalse(template.contains("aria-label=\"打开"));
        assertTrue(template.contains("href=\"https://ai.example.invalid/zepp\">"));
        assertTrue(defaultProjects.contains("href=\"http://localhost:8091/puke\">"));
        // 折叠起来的项目不进 Tab 顺序
        assertTrue(template.contains("href=\"https://example.invalid\" tabindex=\"-1\""));
        assertTrue(template.contains("href=\"https://ai.example.invalid\" tabindex=\"-1\""));
        assertTrue(template.contains("href=\"https://gitee.com/zou-xiangfa/douyin-spark\" tabindex=\"-1\""));
        assertTrue(template.contains("href=\"http://localhost:8091/zjh\" tabindex=\"-1\""));
        assertTrue(template.contains("href=\"https://ai.example.invalid/qzone\" tabindex=\"-1\""));
        assertTrue(template.contains("href=\"http://localhost:8091/zxf-hq\" tabindex=\"-1\""));
        assertTrue(template.contains("id=\"home-mini-program-trigger\" type=\"button\""));
        assertTrue(template.contains("aria-haspopup=\"dialog\" aria-expanded=\"false\""));
        assertTrue(template.contains("home-project-icon home-project-icon-image home-project-icon-chuixiang"));
        assertTrue(template.contains("/images/chuixiang-project-icon.jpg?v=20261006a"));
        assertTrue(template.contains("width=\"160\" height=\"160\" draggable=\"false\" alt=\"\""));
        assertTrue(template.contains("role=\"dialog\" aria-modal=\"true\" aria-hidden=\"true\""));
        assertTrue(template.contains("data-mini-program-close aria-label=\"关闭小程序码\""));
        assertTrue(template.contains("<img data-src=\"/images/chuixiang-mini-program.jpg?v=20261005a\""),
                "小程序码只在打开弹窗时才取，模板里不能直接写 src");
        assertTrue(template.contains("/js/home-mini-program.js?v=20261007a"));
        assertFalse(template.contains("不限字数"));
        assertFalse(template.contains("href=\"#\""));
    }

    @Test
    void everyProjectUsesTheFinalNameAndAConcreteDescription() throws IOException {
        String template = readResource("templates/themes/pinghsu/index.html");

        assertTrue(template.contains("<b>炊想</b>"));
        assertTrue(template.contains("说一道菜，配成一桌饭"));
        assertTrue(template.contains("<b>通意千应</b>"));
        assertTrue(template.contains("多模型问答，支持文件与语音"));
        assertTrue(template.contains("<b>抖音续火花</b>"));
        assertTrue(template.contains("每日自动问候，轻松续上好友火花"));
        assertTrue(template.contains("<b>QQ空间时光库</b>"));
        assertTrue(template.contains("备份说说、评论与留言，留住旧时光"));
        assertFalse(template.contains("QQ 空间时光库"));
        assertTrue(template.contains("<b>金叶炸金花</b>"));
        assertTrue(template.contains("实时开房，好友在线同桌竞技"));
        assertTrue(template.contains("<b>VX步数助手</b>"));
        assertTrue(template.contains("同步微信步数，快捷调整数据"));
        assertTrue(template.contains("<b>打牌记账</b>"));
        assertTrue(template.contains("牌桌上的账本"));
        assertTrue(template.contains("<b>站点成员专属</b>"));
        assertTrue(template.contains("珍藏相爱时光与专属浪漫"));
        assertTrue(template.contains("<b>个人简历</b>"));
        assertTrue(template.contains("我的经历、作品与联系方式"));
        assertTrue(template.contains("<b>新年烟花</b>"));
        assertTrue(template.contains("点燃新年祝福，收藏掌上烟花"));
        assertTrue(template.contains("<b>一千天纪念日</b>"));
        assertTrue(template.contains("第一个1000天的照片与故事"));
        assertFalse(template.contains("<b>在线炸金花</b>"));
        assertFalse(template.contains("<b>步数助手</b>"));
    }

    @Test
    void dialogPreservesPagePositionAndSupportsKeyboardClosing() throws IOException {
        String script = readResource("static/js/home-mini-program.js");

        assertTrue(script.contains("PageScrollStability.acquire('home-mini-program')"));
        assertTrue(script.contains("PageScrollStability.release(scrollLock)"));
        assertTrue(script.contains("PageScrollStability.focusWithoutScrolling(element, position)"));
        assertTrue(script.contains("if (event.target === overlay)"));
        assertTrue(script.contains("event.key === 'Escape'"));
        assertTrue(script.contains("event.key !== 'Tab'"));
        assertTrue(script.contains("trigger.setAttribute('aria-expanded', 'false')"));
        assertFalse(script.contains("location.hash"));
        assertFalse(script.contains("scrollIntoView"));
        // 小程序码打开弹窗（或指到入口）时才取
        assertTrue(script.contains("codeImage.setAttribute('src', codeImage.getAttribute('data-src'))"));
        assertTrue(script.matches("(?s).*function openDialog\\(\\) \\{.*?loadCodeImage\\(\\);.*"));
    }

    @Test
    void stylesProvideMobileSheetDarkThemeAndReducedMotion() throws IOException {
        String stylesheet = readResource("static/css/airjournal.css");

        assertTrue(stylesheet.contains(".home-mini-program-overlay"));
        assertTrue(stylesheet.contains(".home-project-icon-image img {\n    display: block;"));
        assertTrue(stylesheet.contains(".home-project-icon-image {\n    overflow: hidden;"));
        assertTrue(stylesheet.contains("border: 1px solid rgba(64, 91, 220, .32)"));
        assertTrue(stylesheet.contains("box-shadow: inset 0 1px 0 rgba(255, 255, 255, .72)"));
        assertTrue(stylesheet.contains(".home-project-item-featured .home-project-arrow"));
        // 与站点主色同一个变量（暗色主题下跟着变），不再写死 #526bea
        assertTrue(stylesheet.contains("background: var(--air-primary)"));
        // 炊想图标是满版彩色的：铺满、圆角裁掉，不再像原来的线条图标那样用滤镜染白
        assertTrue(stylesheet.contains(".home-project-icon-chuixiang {\n    overflow: hidden;"));
        assertFalse(stylesheet.contains("filter: brightness(0) invert(1)"));
        assertTrue(stylesheet.contains("html[data-blog-theme=\"dark\"] .home-project-item-featured"));
        assertFalse(stylesheet.contains("box-shadow: inset 3px 0 0"));
        assertFalse(stylesheet.contains(".home-project-item-featured::before"));
        assertTrue(stylesheet.contains(".home-mini-program-overlay.is-open"));
        assertTrue(stylesheet.contains("@media (max-width: 600px)"));
        assertTrue(stylesheet.contains("place-items: end center"));
        assertTrue(stylesheet.contains("env(safe-area-inset-bottom)"));
        assertTrue(stylesheet.contains("max-height: min(92vh, 760px)"));
        assertTrue(stylesheet.contains("max-height: min(92dvh, 760px)"));
        assertTrue(stylesheet.contains("@media (prefers-reduced-motion: reduce)"));
        assertTrue(stylesheet.contains("html[data-blog-theme=\"dark\"] .home-mini-program-panel"));
        assertTrue(stylesheet.contains("overscroll-behavior: contain"));
    }

    @Test
    void everyProjectHasItsOwnFullBleedAppIcon() throws IOException {
        // 10-07：以前只有炊想是应用图标，其余是 Font Awesome 线条字；现在每个项目一枚满版 SVG 图标（同一套渐变底 + 白色图形）
        String[][] icons = {{"VX步数助手", "steps"}, {"打牌记账", "puke"}, {"个人简历", "resume"}, {"通意千应", "tongyi"}, {"抖音续火花", "douyin"},
                {"QQ空间时光库", "qzone"}, {"金叶炸金花", "zjh"}, {"站点成员专属", "qiqi"}, {"新年烟花", "fireworks"}, {"一千天纪念日", "days"}};
        for (String path : new String[]{"templates/themes/pinghsu/index.html", "templates/components/home.html"}) {
            String template = readResource(path);
            String list = template.substring(template.indexOf("<div class=\"home-project-list\">"),
                    template.indexOf("id=\"home-project-toggle\""));
            assertFalse(list.matches("(?s).*class=\"home-project-icon[^\"]*\"[^>]*>\\s*<i class=\"fa.*"),
                    path + " 的项目图标不该再是 Font Awesome 字");
            for (String[] icon : icons) {
                int name = list.indexOf("<b>" + icon[0] + "</b>");
                int img = list.lastIndexOf("/images/projects/" + icon[1] + ".svg?v=", name);
                assertTrue(name > 0 && img > list.lastIndexOf("class=\"home-project-item", name), path + " " + icon[0]);
                String svg = readResource("static/images/projects/" + icon[1] + ".svg");
                assertTrue(svg.startsWith("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 160 160\">"), icon[1]);
                assertFalse(svg.contains("<text"), icon[1] + " 不能依赖字体");
            }
            assertEquals(11, countOccurrences(list, "home-project-icon home-project-icon-image"), path);
        }
    }

    @Test
    void bundledMiniProgramCodeKeepsItsOriginalSquareResolution() throws IOException {
        try (InputStream input = resource("static/images/chuixiang-mini-program.jpg")) {
            BufferedImage image = ImageIO.read(input);
            assertNotNull(image);
            assertEquals(430, image.getWidth());
            assertEquals(430, image.getHeight());
        }
    }

    @Test
    void projectIconIsTheSmallChuixiangAppIcon() throws IOException {
        // 炊想应用图标（小程序仓库 design/app-icon-1024.png）缩到 160×160：显示 40px，4 倍屏也够；满版不透明，圆角由样式裁
        try (InputStream input = resource("static/images/chuixiang-project-icon.jpg")) {
            BufferedImage image = ImageIO.read(input);
            assertNotNull(image);
            assertEquals(160, image.getWidth());
            assertEquals(160, image.getHeight());
        }
    }

    @Test
    void zxfHqCopyKeepsTheStoryButRemovesTheOutdatedAndAwkwardWording() throws IOException {
        String template = readResource("templates/themes/pinghsu/zxf-hq.html");
        String talkScript = readResource("static/js/talk.js");

        assertTrue(template.contains("<html lang=\"zh-CN\">"));
        assertTrue(template.contains("<title>ZXF &amp; HQ | 第一个1000天纪念日</title>"));
        assertTrue(template.contains("ZXF 与 HQ 一起走过的第一个1000天纪念页"));
        assertTrue(template.contains("故事还没有结束，下一页由我们一起写"));
        assertTrue(template.contains("爱你的发发"));
        assertTrue(talkScript.contains(".type(\"一起走过的第一个1000天\")"));
        assertFalse(template.contains("Welcome to our space"));
        assertFalse(template.contains("框架构造"));
        assertFalse(template.contains("More？"));
        assertFalse(template.contains("## 爱你的发发"));
    }

    @Test
    void anniversaryUsesItsOwnWarmStoryAndDataTypography() throws IOException {
        String template = readResource("templates/themes/pinghsu/anniversary.html");

        assertTrue(template.contains("<body class=\"anniversary-page\">"));
        assertTrue(template.contains("--anniversary-font-story: \"LXGW WenKai Screen\""));
        assertTrue(template.contains("--anniversary-font-data: \"Inter\""));
        assertTrue(template.contains("html body.anniversary-page .hero-title"));
        assertTrue(template.contains("html body.anniversary-page .timeline-title"));
        assertTrue(template.contains("html body.anniversary-page .stat-value"));
        assertTrue(template.contains("font-variant-numeric: tabular-nums"));
        assertFalse(template.contains("--font-display: var(--blog-font-sans)"));
    }

    @Test
    void loveTimerUsesAPersonalQHeartMarkInBothThemes() throws IOException {
        String template = readResource("templates/themes/pinghsu/index.html");
        String stylesheet = readResource("static/css/airjournal.css");

        assertTrue(template.contains("home-widget-heart home-widget-love-mark"));
        assertTrue(template.contains("home-widget-love-initial\">Q</span>"));
        assertTrue(template.contains("fa fa-heart home-widget-love-spark"));
        assertTrue(stylesheet.contains(".home-widget-love-mark {"));
        assertTrue(stylesheet.contains("border-radius: 0;"));
        assertTrue(stylesheet.contains("background: transparent;"));
        assertTrue(stylesheet.contains("box-shadow: none;"));
        assertTrue(stylesheet.contains(".home-widget-love-initial {"));
        assertTrue(stylesheet.contains("font-size: 24px;"));
        assertTrue(stylesheet.contains(".home-widget-love-spark {"));
        assertTrue(stylesheet.contains("font-size: 8px;"));
        assertTrue(stylesheet.contains("html[data-blog-theme=\"dark\"] .home-widget-love-mark"));
    }

    private InputStream resource(String path) throws IOException {
        InputStream input = Thread.currentThread().getContextClassLoader().getResourceAsStream(path);
        if (input == null) {
            throw new IOException("测试资源不存在: " + path);
        }
        return input;
    }

    private String readResource(String path) throws IOException {
        if (path.startsWith("templates/")) return TemplateResources.read(path);
        try (InputStream input = resource(path); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int read;
            while ((read = input.read(buffer)) != -1) {
                output.write(buffer, 0, read);
            }
            return new String(output.toByteArray(), StandardCharsets.UTF_8).replace("\r\n", "\n");
        }
    }

    private int countOccurrences(String text, String token) {
        int count = 0;
        int index = 0;
        while ((index = text.indexOf(token, index)) >= 0) {
            count++;
            index += token.length();
        }
        return count;
    }
}
