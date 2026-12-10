package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 2026-10-07 后台重做：通用界面（外壳、页头、卡片、按钮、表单、表格、分页、弹窗）在 admin-ui.css，
 * admin-responsive.css 只留页面专属样式，站点主题的 themes/<id>/admin.css 只改令牌。
 * 窄屏（<1200px）侧栏变抽屉、底部出现导航条；<768px 表格变卡片、弹窗从底部弹出。
 */
class AdminRedesignContractTest {

    private static final Path RESOURCES = Paths.get("src/main/resources");
    private static final String[] THEMES = {"firefly", "paper", "pictorial", "bento", "galaxy"};

    @Test
    void shellHasSidebarBrandTopbarAndPhoneTabbar() throws IOException {
        String macros = read("templates/admin/module/macros.html");
        assertThat(macros).contains("class=\"admin-sidebar__brand\"", "class=\"admin-topbar__brand\"",
                "class=\"admin-tabbar\"", "admin-tabbar__menu\" data-toggle=\"sidebar\"");
        assertThat(read("static/js/admin-core.js")).contains("$('body').addClass('admin-typing')");
        // 样式表顺序：页面专属 → 通用界面 → 主题令牌
        int responsive = macros.indexOf("@{/css/admin-responsive.css}");
        int ui = macros.indexOf("@{/css/admin-ui.css}");
        int theme = macros.indexOf("/css/themes/{t}/admin.css");
        assertThat(responsive).isPositive();
        assertThat(ui).isGreaterThan(responsive);
        assertThat(theme).isGreaterThan(ui);
        // 删除 / 移入回收站的确认按钮是危险色
        assertThat(macros).contains("class=\"btn btn-danger\" onclick=\"remove()\"", "class=\"btn btn-danger\" onclick=\"recycle()\"");
    }

    /** 侧栏分组：内容 / 站点 / 小程序 / 系统；只有小程序八项折叠，不再有「用户 → 个人资料」这种只装一项的折叠。 */
    @Test
    void sidebarIsGroupedAndFlat() throws IOException {
        String macros = read("templates/admin/module/macros.html");
        String menu = macros.substring(macros.indexOf("<ul class=\"app-menu\">"), macros.indexOf("<div class=\"admin-sidebar__foot\">"));
        int content = menu.indexOf("<span>内容</span>");
        int site = menu.indexOf("<span>站点</span>");
        int miniapp = menu.indexOf("<span>小程序</span>");
        int system = menu.indexOf("<span>系统</span>");
        assertThat(content).isPositive();
        assertThat(site).isGreaterThan(content);
        assertThat(miniapp).isGreaterThan(site);
        assertThat(system).isGreaterThan(miniapp);
        assertThat(menu.split("data-toggle=\"treeview\"", -1)).as("只有小程序一组折叠").hasSize(2);
        for (String href : new String[]{"/admin/article", "/admin/category", "/admin/tag", "/admin/page", "/admin/comments", "/admin/image"}) {
            int at = menu.indexOf("href=\"" + href + "\"");
            assertThat(at).as(href + " 在「内容」里").isGreaterThan(content).isLessThan(site);
        }
        for (String href : new String[]{"/admin/themes", "/admin/menus", "/admin/links", "/admin/music"}) {
            int at = menu.indexOf("href=\"" + href + "\"");
            assertThat(at).as(href + " 在「站点」里").isGreaterThan(site).isLessThan(miniapp);
        }
        for (String href : new String[]{"/admin/option", "/admin/profile"}) {
            assertThat(menu.indexOf("href=\"" + href + "\"")).as(href + " 在「系统」里").isGreaterThan(system);
        }
        // 「写文章」在顶栏和手机底部导航，侧栏不重复
        assertThat(menu).doesNotContain("/admin/article/new");
    }

    @Test
    void genericUiLivesInAdminUiAndThemesOnlySetTokens() throws IOException {
        String ui = read("static/css/admin-ui.css");
        assertThat(ui).contains("--admin-primary-ink:", ".admin-tabbar {", "table.admin-responsive-table",
                "@media (max-width: 767px)", ".modal.fade .modal-dialog");
        String responsive = read("static/css/admin-responsive.css");
        assertThat(responsive).doesNotContain("/* Shell */", "/* Tables */", "/* Dropdowns and dialogs */");
        for (String theme : THEMES) {
            String css = read("static/css/themes/" + theme + "/admin.css");
            String body = css.substring(css.indexOf("*/") + 2).trim();
            assertThat(body).as(theme).startsWith(":root {").endsWith("}");
            assertThat(body.indexOf('{')).as(theme + " 只有一个 :root 块").isEqualTo(body.lastIndexOf('{'));
            assertThat(body).as(theme).doesNotContain("!important", "@layer");
        }
    }

    @Test
    void standalonePagesLoadTheSameStylesheetsWithContentHashes() throws IOException {
        for (String page : new String[]{"admin/admin_login.html", "admin/install.html", "admin/part/view_logs.html",
                "admin/part/open_choice.html", "admin/part/view_details.html", "themes/pinghsu/module/options.html"}) {
            String html = read("templates/" + page);
            assertThat(html).as(page).contains("th:href=\"@{/css/admin-responsive.css}\"", "th:href=\"@{/css/admin-ui.css}\"",
                    "/css/themes/{t}/admin.css").doesNotContain("admin-responsive.css?v=");
        }
    }

    /** 10-07 细节：评论页跟主题、删除不写进表单隐藏字段、长列表可筛选、提示条不带「提示」标题。 */
    @Test
    void pageDetailsFollowTheThemeAndDeletesDoNotTouchTheForm() throws IOException {
        String comments = read("static/css/extracted/admin-admin_comments.css");
        assertThat(comments).contains("--admin-comments-primary: var(--admin-primary-ink);", "--admin-comments-bg: var(--admin-canvas);")
                .doesNotContain("#2457d6", "font-weight: 800");
        assertThat(read("templates/admin/admin_comments.html")).contains("function commentNotice(message)", "<h1><i class=\"fa fa-comment-o\"></i>评论</h1>")
                .doesNotContain(" alert(");
        // 删除标签 / 分类 / 菜单：id 记在 pendingRemoveId，不写左边表单的隐藏字段（否则取消后再保存会覆盖那一条）
        for (String[] page : new String[][]{{"admin_tag", "tagid"}, {"admin_category", "categoryid"}, {"admin_menus", "menuId"}}) {
            String html = read("templates/admin/" + page[0] + ".html");
            assertThat(html).as(page[0]).contains("pendingRemoveId = ", "if (pendingRemoveId == null) return;")
                    .doesNotContain("$(\"#" + page[1] + "\").val(" + page[1].replace("id", "Id"));
        }
        assertThat(read("templates/admin/admin_tag.html")).contains("data-filter-target=\"#tagTable\"");
        assertThat(read("templates/admin/admin_category.html")).contains("data-filter-target=\"#categoryTable\"", "#lists.size(Categorys)");
        assertThat(read("static/js/admin-core.js")).contains("$('[data-filter-target]').each(");
        assertThat(read("static/js/mayday.js")).contains("heading : false,").doesNotContain("heading : '提示'");
    }

    private static String read(String path) throws IOException {
        return new String(Files.readAllBytes(RESOURCES.resolve(path)), StandardCharsets.UTF_8);
    }
}
