package com.zou.blog.ui;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.github.pagehelper.PageInfo;
import com.zou.blog.config.thymeleaf.dialect.ThSysDialect;
import com.zou.blog.model.domain.ArticleCustom;
import com.zou.blog.model.domain.Attachment;
import com.zou.blog.model.domain.Category;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.domain.Link;
import com.zou.blog.model.domain.Log;
import com.zou.blog.model.domain.Menu;
import com.zou.blog.model.domain.Music;
import com.zou.blog.model.domain.Tag;
import com.zou.blog.model.domain.User;
import com.zou.blog.model.dto.NeteaseSong;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring5.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.servlet.JavaxServletWebApplication;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 把全部后台页面用接近真实的假数据渲染成静态 HTML，供浏览器里逐页检查 PC / 移动端排版。
 *
 * <p>后台必须登录，而这些页面的样式问题只有真正铺上数据才看得出来（长标题、长链接、宽表格）。
 * 默认不运行；需要时：</p>
 * <pre>mvn -pl blog test -Dmaven.test.skip=false -Dtest=AdminLayoutSnapshots -Dadmin.snapshots=true</pre>
 * <p>输出到 blog/target/admin-snapshots/，用任意静态服务器把它和 src/main/resources/static
 * 的各子目录挂在同一个根下即可（页面里的资源都是 /plugins/...、/css/... 这类绝对路径）。</p>
 */
@EnabledIfSystemProperty(named = "admin.snapshots", matches = "true")
class AdminLayoutSnapshots {

    private static final String LONG_TITLE =
            "Spring Boot 2.7 聚合工程在 1.7G 小内存服务器上的内存调优实录：从 OOM 到稳定运行三十五天";
    private static final String LONG_URL =
            "https://media.example.com/blog_cover/a-very-long-object-key-name-for-layout-checking-2026-09-22.jpg";

    @Test
    void renderEveryAdminPage() throws IOException {
        Path out = Paths.get("target", "admin-snapshots");
        Files.createDirectories(out);

        Map<String, Map<String, Object>> pages = previewModels();

        List<String> failures = new ArrayList<>();
        for (Map.Entry<String, Map<String, Object>> page : pages.entrySet()) {
            String name = page.getKey();
            try {
                String html = render("admin/" + name, page.getValue());
                Files.write(out.resolve(name.replace('/', '_') + ".html"),
                        html.getBytes(StandardCharsets.UTF_8));
            } catch (RuntimeException error) {
                Throwable root = error;
                while (root.getCause() != null) root = root.getCause();
                failures.add(name + ": " + root);
            }
        }
        if (!failures.isEmpty()) {
            throw new AssertionError(String.join("\n", failures));
        }
    }

    static Map<String, Map<String, Object>> previewModels() {
        Map<String, Map<String, Object>> pages = new LinkedHashMap<>();
        pages.put("admin_index", index());
        pages.put("admin_article", articleList());
        pages.put("admin_new_article", editorModel(false));
        pages.put("admin_edit_article", editorModel(true));
        pages.put("admin_page", articleList());
        pages.put("admin_new_page", new HashMap<>());
        pages.put("admin_edit_page", editorModel(true));
        pages.put("admin_comments", comments());
        pages.put("admin_category", single("Categorys", categories()));
        pages.put("admin_tag", single("tags", tags()));
        pages.put("admin_links", links());
        pages.put("admin_menus", single("menus", menus()));
        pages.put("admin_image", imageLibrary());
        pages.put("admin_user", single("user", user()));
        pages.put("admin_options", new HashMap<>());
        pages.put("admin_music", music());
        pages.put("admin_login", new HashMap<>());
        pages.put("install", single("isInstall", false));
        pages.put("part/view_logs", single("logs", new PageInfo<>(logs())));
        pages.put("part/view_details", single("attachment", attachments().get(0)));
        pages.put("part/open_choice", open());
        pages.put("part/article_preview", new HashMap<>());

        pages.put("admin_themes", new HashMap<>());
        return pages;
    }

    private static Map<String, Object> index() {
        Map<String, Object> model = new HashMap<>();
        model.put("countPublish", 358);
        model.put("countLinks", 23);
        model.put("countAttachment", 247);
        model.put("establishDate", 1392L);
        model.put("articles", articles());
        model.put("logs", logs());
        model.put("commentCount", "1033");
        return model;
    }

    private static Map<String, Object> articleList() {
        Map<String, Object> model = new HashMap<>();
        model.put("info", new PageInfo<>(articles()));
        model.put("published", 358);
        model.put("draft", 4);
        model.put("recycle", 2);
        model.put("status", 0);
        return model;
    }

    private static Map<String, Object> editorModel(boolean editing) {
        Map<String, Object> model = new HashMap<>();
        model.put("categorys", categories());
        model.put("tags", tags());
        if (editing) {
            ArticleCustom article = articles().get(0);
            article.setArticleContentMd("## 背景\n\n正文 **加粗** 与 `code`。\n\n```java\nclass A {}\n```\n");
            article.setCategorys("1,2");
            article.setTags("1");
            model.put("articleCustom", article);
        }
        return model;
    }

    private static Map<String, Object> comments() {
        Page<Comments> page = new Page<>(1, 10);
        List<Comments> records = new ArrayList<>();
        for (int i = 1; i <= 10; i++) {
            Comments c = new Comments();
            c.setId(1000 + i);
            c.setNickname(i % 3 == 0 ? "一个名字特别特别长的访客昵称用于检查换行" : "访客" + i);
            c.setEmail("29" + i + "12345678@qq.com");
            c.setContent(i % 2 == 0
                    ? "写得很好！<img src=\"/img/emoji/xixi.png\"> 想问一下文中提到的 binlog_row_image 改成 MINIMAL 之后，"
                    + "如果以后要接 CDC 是不是还得改回来？另外附个链接 https://example.com/a/very/long/path/that/should/wrap/nicely"
                    : "沙发");
            c.setCreateTime(new Date());
            c.setBlogId(12);
            c.setBlogUrl("8887bd24be");
            c.setIsVisible(i % 4);
            c.setAvatar("https://q1.qlogo.cn/g?b=qq&nk=10001&s=100");
            c.setProvince("湖南省衡阳市衡阳县");
            c.setIp("110.52.132.78");
            c.setParentId(i % 3 == 0 ? 1001 : -1);
            c.setParentName(i % 3 == 0 ? "访客1" : null);
            c.setAuditStatus(i % 3);
            c.setAuditReason(i % 3 == 2 ? "包含疑似广告链接，需人工复核" : null);
            records.add(c);
        }
        page.setRecords(records);
        page.setTotal(1033);
        Map<String, Object> model = new HashMap<>();
        model.put("commentPage", page);
        model.put("currentPage", 1);
        model.put("pageSize", 10);
        model.put("totalPages", 104L);
        model.put("status", null);
        model.put("keyword", "");
        model.put("sortOrder", "");
        return model;
    }

    private static Map<String, Object> links() {
        Map<String, Object> model = new HashMap<>();
        model.put("links", linkList());
        model.put("keyword", "");
        return model;
    }

    private static Map<String, Object> music() {
        List<Music> list = new ArrayList<>();
        for (int i = 1; i <= 6; i++) {
            Music m = new Music();
            m.setId(i);
            m.setTitle(i == 2 ? "一首名字非常长的歌曲（Live 版）- 2026 巡回演唱会北京站现场录音" : "晴天");
            m.setArtist("周杰伦");
            m.setAlbum("叶惠美");
            m.setCoverUrl("/img/bg2.jpg");
            m.setAudioUrl("https://music.163.com/song/media/outer/url?id=18619" + i + ".mp3");
            m.setSourceId("18619" + i);
            m.setDuration(269);
            m.setSort(i);
            m.setEnabled(i % 2);
            m.setCreateTime(new Date());
            list.add(m);
        }
        List<NeteaseSong> songs = new ArrayList<>();
        for (int i = 1; i <= 4; i++) {
            NeteaseSong s = new NeteaseSong();
            s.setSongId("33894312" + i);
            s.setTitle("情非得已" + (i == 3 ? "（电视剧《流星花园》插曲）" : ""));
            s.setArtist("庾澄庆");
            s.setAlbum("情非得已");
            s.setCoverUrl("/img/bg2.jpg");
            s.setDuration(264);
            s.setDurationText("04:24");
            s.setCopyrightRestricted(i == 2);
            s.setAlreadyAdded(i == 4);
            songs.add(s);
        }
        Map<String, Object> model = new HashMap<>();
        model.put("musicList", list);
        model.put("keyword", "");
        model.put("neteaseSongs", songs);
        return model;
    }

    private static Map<String, Object> imageLibrary() {
        Map<String, Object> model = new HashMap<>();
        model.put("images", com.zou.blog.service.image.ImageLibraryFixtures.sample());
        model.put("totalMb", "4.3");
        model.put("unusedCount", 9);
        model.put("deleteVerified", false);
        return model;
    }

    private static Map<String, Object> open() {
        Map<String, Object> model = new HashMap<>();
        model.put("info", new PageInfo<>(attachments()));
        model.put("id", "blogLogo");
        return model;
    }

    private static List<ArticleCustom> articles() {
        List<ArticleCustom> list = new ArrayList<>();
        for (int i = 1; i <= 10; i++) {
            ArticleCustom a = new ArticleCustom();
            a.setId(i);
            a.setUserId(1);
            a.setArticleTitle(i == 1 ? LONG_TITLE : "Redis 缓存穿透、击穿、雪崩" + i);
            a.setArticleUrl("8887bd24b" + i);
            a.setArticleStatus(i == 3 ? 1 : 0);
            a.setArticleType(0);
            a.setArticlePost("post");
            a.setArticleComment(0);
            a.setArticleViews(12345L * i);
            a.setArticleNewstime(new Date());
            a.setArticleUpdatetime(new Date());
            a.setArticleSummary("摘要");
            a.setArticleThumbnail(LONG_URL);
            a.setCategorysName("后端,数据库,运维");
            a.setCategorysUrl("backend,database,ops");
            a.setTagsName("Spring Boot,MySQL,调优");
            a.setTagsUrl("spring-boot,mysql,tuning");
            list.add(a);
        }
        return list;
    }

    private static List<Category> categories() {
        List<Category> list = new ArrayList<>();
        String[] names = {"后端", "数据库", "运维", "前端", "生活随笔", "读书笔记", "一个很长很长的分类名称用于测试"};
        for (int i = 0; i < names.length; i++) {
            Category c = new Category();
            c.setCategoryId(i + 1);
            c.setCategoryName(names[i]);
            c.setCategoryUrl("category-" + (i + 1));
            c.setCategoryDescribe(i == 6 ? "描述也很长：" + LONG_TITLE : "分类描述");
            list.add(c);
        }
        return list;
    }

    private static List<Tag> tags() {
        List<Tag> list = new ArrayList<>();
        for (int i = 1; i <= 12; i++) {
            Tag t = new Tag();
            t.setTagId(i);
            t.setTagName(i == 5 ? "SpringBootAutoConfigurationDeepDive" : "标签" + i);
            t.setTagUrl("tag-" + i);
            list.add(t);
        }
        return list;
    }

    private static List<Link> linkList() {
        List<Link> list = new ArrayList<>();
        for (int i = 1; i <= 8; i++) {
            Link l = new Link();
            l.setLinkId(i);
            l.setLinkName(i == 2 ? "一个名字很长的朋友的技术博客站点" : "朋友" + i);
            l.setLinkUrl(i == 2 ? "https://this-is-a-really-long-domain-name-for-testing.example.com/blog/" : "https://example.com");
            l.setLinkLogo("/images/projects/resume.svg");
            l.setLinkDescribe("友链描述");
            list.add(l);
        }
        return list;
    }

    private static List<Menu> menus() {
        List<Menu> list = new ArrayList<>();
        String[] names = {"首页", "归档", "友链", "关于", "时光机"};
        for (int i = 0; i < names.length; i++) {
            Menu m = new Menu();
            m.setMenuId(i + 1);
            m.setMenuName(names[i]);
            m.setMenuIcon("fa fa-home");
            m.setMenuSort(i);
            m.setMenuTarget("_self");
            m.setMenuUrl("/" + (i == 4 ? "a/very/long/menu/url/for/layout/check" : "p" + i));
            list.add(m);
        }
        return list;
    }

    private static List<Attachment> attachments() {
        List<Attachment> list = new ArrayList<>();
        for (int i = 1; i <= 12; i++) {
            Attachment a = new Attachment();
            a.setId(i);
            a.setPictureName("IMG_2026092" + i + "_screenshot_with_long_name.png");
            a.setPicturePath("/img/bg3.jpg");
            a.setPictureSmallPath("/img/bg3.jpg");
            a.setPictureType("image/png");
            a.setPictureCreateDate(new Date());
            a.setPictureSize("1.2MB");
            a.setPictureSuffix(".png");
            a.setPictureWh("1920x1080");
            list.add(a);
        }
        return list;
    }

    private static List<Log> logs() {
        List<Log> list = new ArrayList<>();
        for (int i = 1; i <= 8; i++) {
            Log l = new Log();
            l.setLogId(i);
            l.setLogTitle(i % 2 == 0 ? "登录后台" : "发布文章");
            l.setLogContent(i == 3 ? "发布文章：" + LONG_TITLE : "登录成功");
            l.setLogIp("110.52.132.78");
            l.setLogDate(new Date());
            list.add(l);
        }
        return list;
    }

    private static User user() {
        User u = new User();
        u.setUserId(1);
        u.setUserName("admin");
        u.setUserDisplayName("Mayday");
        u.setUserEmail("owner@example.invalid");
        u.setUserPortrait("/img/cat.gif");
        u.setUserExplain("一个喜欢折腾服务器的后端开发");
        return u;
    }

    private static Map<String, Object> single(String key, Object value) {
        Map<String, Object> model = new HashMap<>();
        model.put(key, value);
        return model;
    }

    static String render(String template, Map<String, Object> variables) {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setCharacterEncoding("UTF-8");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        engine.addDialect(new ThSysDialect());
        MockServletContext servletContext = new MockServletContext();
        MockHttpServletRequest request = new MockHttpServletRequest(servletContext);
        request.getSession().setAttribute("user", user());
        request.getSession().setAttribute("user_session", user());
        WebContext context = new WebContext(JavaxServletWebApplication.buildApplication(servletContext)
                .buildExchange(request, new MockHttpServletResponse()), Locale.ROOT);
        Map<String, String> options = new HashMap<>();
        options.put("blog_name", "Mayday的博客");
        options.put("blog_url", "http://localhost:8091");
        options.put("blog_logo", LONG_URL);
        options.put("ico_logo", "/img/favicon.ico");
        options.put("seo_keyword", "Java,Spring Boot,MySQL");
        options.put("seo_describe", "一个后端开发的技术博客");
        options.put("email_username", "owner@example.invalid");
        options.put("index_article", "10");
        options.put("rss_number", "10");
        options.put("post_summary", "120");
        context.setVariable("options", options);
        context.setVariable("csrfToken", "snapshot");
        context.setVariable("csrfParamName", "_csrf");
        context.setVariable("csrfHeaderName", "X-CSRF-TOKEN");
        for (Map.Entry<String, Object> entry : variables.entrySet()) {
            context.setVariable(entry.getKey(), entry.getValue());
        }
        return engine.process(template, context);
    }
}
