package com.zou.blog.ui;

import com.zou.blog.config.thymeleaf.dialect.ThSysDialect;
import com.zou.blog.model.dto.NeteaseSong;
import com.zou.blog.service.MusicService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring5.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.servlet.JavaxServletWebApplication;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 音乐播放器的几条硬约束。
 */
class MusicPlayerContractTest {

    @Test
    void thePlayerIsWiredIntoEveryFrontPage() throws IOException {
        String header = resource("templates/themes/pinghsu/header.html");

        // header 被所有前台页面引用，播放器挂在这里才能每页都有
        assertThat(header).contains("@{/css/blog-music-player.css}");
        assertThat(header).contains("@{/js/blog-music-player.js}");
        // 脚本在 <head> 且 defer：整页重载时不阻塞解析
        assertThat(header).contains("blog-music-player.js}\" defer");
    }

    @Test
    void allThreePlayModesAreImplemented() throws IOException {
        String js = resource("static/js/blog-music-player.js");

        assertThat(js).contains("\"order\"");
        assertThat(js).contains("\"shuffle\"");
        assertThat(js).contains("\"single\"");
        assertThat(js).contains("顺序播放");
        assertThat(js).contains("随机播放");
        assertThat(js).contains("单曲循环");
        // 随机要走完一轮再开新的一轮，否则会连着放同一首
        assertThat(js).contains("nextShuffleIndex");
    }

    /**
     * 翻页不保留播放状态。
     *
     * <p>本站每次跳转都是整页重载，音频随页面一起没掉。曾经试过把进度和播放状态
     * 存下来、新页面接着放，但移动端必然拦自动播放，那条"被拦就展开播放器"的
     * 兜底会让播放器在每个页面自己弹开，很吵。改成只记偏好（模式、音量、
     * 上次选中的曲目），每页都从收起、暂停开始。</p>
     */
    @Test
    void navigationDoesNotCarryPlaybackState() throws IOException {
        String js = resource("static/js/blog-music-player.js");

        assertThat(js).doesNotContain("state.playing");
        assertThat(js).doesNotContain("state.position");
        assertThat(js).doesNotContain("pagehide");
        // 存的只是偏好
        assertThat(js).contains("state.mode");
        assertThat(js).contains("state.volume");
    }

    /**
     * 手机上的触控目标不能沿用桌面的 32px。
     */
    @Test
    void touchTargetsAreBigEnoughOnPhones() throws IOException {
        String css = resource("static/css/blog-music-player.css");

        int mobile = css.indexOf("@media (max-width: 768px)");
        assertThat(mobile).as("应当有窄屏规则").isGreaterThan(0);
        String phone = css.substring(mobile);

        // 44px 是 iOS/Android 都推荐的下限
        assertThat(phone).contains("width: 44px");
        assertThat(phone).contains("height: 44px");
        // 进度条加粗并垫高可点区域，否则手指很难拖准
        assertThat(phone).contains("height: 6px");
        assertThat(phone).contains("background-clip: content-box");
    }

    /**
     * 没人点过播放，播放器就不许自己出声。
     *
     * <p>踩过一次：preload="metadata" 预取失败也会触发 audio 的 error 事件，
     * 而当时的错误处理无条件跳下一首并且 autoplay=true，于是页面一打开
     * 播放器就自己走到了第二首并进入播放态，localStorage 里都记上了。</p>
     */
    @Test
    void aFailedPreloadDoesNotStartPlaybackByItself() throws IOException {
        String js = resource("static/js/blog-music-player.js");

        // 用"用户是否真的要求在放"把预加载失败和播放失败区分开
        assertThat(js).contains("wantPlaying");
        assertThat(js).contains("if (!wantPlaying || tracks.length < 2)");
        // 整张列表都取不到时要停下，不能无限跳
        assertThat(js).contains("consecutiveErrors");
    }

    /**
     * 配色一律走站点令牌，且用长写属性。
     *
     * <p>{@code background: var(--x)} 这种简写在 Chrome 里有两个麻烦：CSSOM 读不出来，
     * 切换主题时也可能不重算——实测暗色下播放键还停在亮色主色上。改成
     * {@code background-color} 长写就正常了。</p>
     */
    @Test
    void theSkinFollowsSiteTokensInsteadOfHardCodedColors() throws IOException {
        String css = resource("static/css/blog-music-player.css");

        assertThat(css).contains("var(--air-primary)");
        assertThat(css).contains("var(--air-surface)");
        assertThat(css).contains("var(--air-line)");
        // 带 var() 的背景一律长写
        assertThat(css).doesNotContain("background: var(");
        // 不许把主色写死，否则暗色主题下对不上
        assertThat(css).doesNotContain("rgba(73, 104, 242");
        assertThat(css).doesNotContain("#4968f2");
        // 取自主题变量的属性一律不要放进 transition：Chrome 会在主题切换后把计算值
        // 冻在旧色上（实测播放键在暗色下停在亮色主色 #4968f2，气泡边框同理）。
        // 改成 background-color 长写也不解决，只能不过渡它们。
        assertThat(css).doesNotContain("background-color .15s");
        assertThat(css).doesNotContain("ease, background ");
        assertThat(css).doesNotContain("border-color .2s");
    }

    @Test
    void theAdminCanMaintainThePlaylist() throws IOException {
        String page = resource("templates/admin/admin_music.html");
        assertThat(page).contains("/admin/music/save");
        assertThat(page).contains("/admin/music/resolve");
        // 改数据一律 POST 带 CSRF，和友链一致
        assertThat(page).contains("submitCsrfPost('/admin/music/remove'");
        assertThat(page).contains("submitCsrfPost('/admin/music/toggle'");

        // 后台侧边栏要有入口，否则页面建好了也没人点得到
        assertThat(resource("templates/admin/module/macros.html")).contains("href=\"/admin/music\"");
    }

    /**
     * 后台搜索要能直接搜网易云并一键添加。
     *
     * <p>在此之前后台只认歌曲 ID/链接，得先去网易云找一遍再把 ID 贴回来。</p>
     */
    @Test
    void theAdminSearchAlsoSearchesNeteaseAndCanAddInOneClick() throws IOException {
        String page = resource("templates/admin/admin_music.html");

        // 搜索结果面板只在搜了东西之后出现，不搜时不该占位置
        assertThat(page).contains("${keyword != null and !#strings.isEmpty(keyword)}");
        assertThat(page).contains("网易云搜索结果");
        assertThat(page).contains("neteaseSongs");
        // 一键添加同样走 CSRF POST，和删除/上下架一致
        assertThat(page).contains("submitCsrfPost('/admin/music/add'");
        // 添加完要回到原来的搜索结果上，所以关键词跟着一起回传
        assertThat(page).contains("keyword: document.getElementById('musicKeyword').value");
        // 版权受限的歌要先标出来，省得添加完才发现前台没声音
        assertThat(page).contains("版权受限");
        // 已经在列表里的不再给添加按钮
        assertThat(page).contains("已在列表");

        // 外部接口挂了不能连累后台自己的列表
        String controller = javaSource("web/controller/admin/MusicController.java");
        assertThat(controller).contains("neteaseError");
        assertThat(controller).contains("catch (IllegalArgumentException e)");
    }

    /**
     * 一键添加必须自己带 CacheEvict。
     *
     * <p>它内部调的 save() 虽然有注解，但同一个 bean 内部调用不过代理，
     * 注解不生效——前台播放列表会一直读到不含新歌的旧缓存。</p>
     */
    @Test
    void oneClickAddEvictsThePlaylistCacheItself() throws IOException {
        String service = javaSource("service/MusicService.java");

        int add = service.indexOf("public Music addFromNetease");
        assertThat(add).as("应当有一键添加方法").isGreaterThan(0);
        String before = service.substring(0, add);
        assertThat(before.substring(before.lastIndexOf("/**")))
                .contains("@CacheEvict(value = MUSIC_CACHE_NAME, allEntries = true)");
    }

    @Test
    void durationIsFormattedForDisplay() {
        assertThat(MusicService.durationText(238)).isEqualTo("3:58");
        assertThat(MusicService.durationText(60)).isEqualTo("1:00");
        assertThat(MusicService.durationText(5)).isEqualTo("0:05");
        assertThat(MusicService.durationText(0)).isEqualTo("—");
        assertThat(MusicService.durationText(null)).isEqualTo("—");
    }

    /**
     * 搜索结果面板得真渲染得出来。
     *
     * <p>模板里的表达式写错了编译期是发现不了的，只有访问页面时才抛——
     * 这个面板又只在搜了关键词之后才出现，很容易一直没人踩到。</p>
     */
    @Test
    void theNeteaseResultPanelActuallyRenders() {
        NeteaseSong free = new NeteaseSong();
        free.setSongId("1330348068");
        free.setTitle("起风了");
        free.setArtist("买辣椒也用券");
        free.setAlbum("起风了");
        free.setCoverUrl("https://p1.music.126.net/cover.jpg");
        free.setDuration(325);
        free.setDurationText(MusicService.durationText(325));

        NeteaseSong owned = new NeteaseSong();
        owned.setSongId("347230");
        owned.setTitle("海阔天空");
        owned.setArtist("Beyond");
        owned.setDurationText(MusicService.durationText(0));
        owned.setCopyrightRestricted(true);
        owned.setAlreadyAdded(true);

        String html = renderAdminMusic("起风了", Arrays.asList(free, owned));

        assertThat(html).contains("网易云搜索结果");
        assertThat(html).contains("起风了");
        assertThat(html).contains("买辣椒也用券");
        assertThat(html).contains("5:25");
        // 时长缺失时不要显示 0:00
        assertThat(html).contains("—");
        // 未添加的给按钮，已添加的给标记
        assertThat(html).contains("一键添加");
        assertThat(html).contains("data-song-id=\"1330348068\"");
        assertThat(html).contains("已在列表");
        assertThat(html).doesNotContain("data-song-id=\"347230\"");
        assertThat(html).contains("版权受限");
        // 整页渲染完了，不是渲染到一半抛错
        assertThat(html.trim()).endsWith("</html>");
    }

    /** 没搜东西时不出这个面板，免得空占一块。 */
    @Test
    void theNeteaseResultPanelIsAbsentWithoutAKeyword() {
        String html = renderAdminMusic(null, Collections.<NeteaseSong>emptyList());

        assertThat(html).doesNotContain("网易云搜索结果");
        assertThat(html.trim()).endsWith("</html>");
    }

    private String renderAdminMusic(String keyword, java.util.List<NeteaseSong> neteaseSongs) {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setCharacterEncoding("UTF-8");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        engine.addDialect(new ThSysDialect());

        MockServletContext servletContext = new MockServletContext();
        MockHttpServletRequest request = new MockHttpServletRequest(servletContext);
        request.setContextPath("");
        request.setRequestURI("/admin/music");
        // 后台页顶栏读登录用户，没有它 macros 的 header 片段直接抛
        com.zou.blog.model.domain.User user = new com.zou.blog.model.domain.User();
        user.setUserName("zou");
        request.getSession(true).setAttribute(
                com.zou.blog.model.dto.MaydayConst.USER_SESSION_KEY, user);
        WebContext context = new WebContext(JavaxServletWebApplication.buildApplication(servletContext)
                .buildExchange(request, new MockHttpServletResponse()), Locale.ROOT);
        // 站点配置平时由全局 ModelAttribute 注入，macros 的 head 片段要读它
        context.setVariable("options", new java.util.HashMap<String, String>());
        context.setVariable("keyword", keyword);
        context.setVariable("neteaseSongs", neteaseSongs);
        context.setVariable("musicList", Collections.emptyList());
        return engine.process("admin/admin_music", context);
    }

    @Test
    void songIdIsRecognisedFromPlainIdAndFromALink() {
        assertThat(MusicService.extractSongId("1330348068")).isEqualTo("1330348068");
        assertThat(MusicService.extractSongId("https://music.163.com/#/song?id=1330348068"))
                .isEqualTo("1330348068");
        assertThat(MusicService.extractSongId("  574566207  ")).isEqualTo("574566207");
        assertThat(MusicService.extractSongId("没有数字")).isNull();
        assertThat(MusicService.extractSongId(null)).isNull();
    }

    /** 有些约束在 Java 源码里，测试直接读源码文件核对。 */
    private String javaSource(String relativePath) throws IOException {
        java.nio.file.Path path = java.nio.file.Paths.get(
                "src/main/java/com/zou/blog", relativePath);
        assertThat(java.nio.file.Files.exists(path)).as("源码 %s", path).isTrue();
        return new String(java.nio.file.Files.readAllBytes(path), StandardCharsets.UTF_8);
    }

    private String resource(String path) throws IOException {
        InputStream input = getClass().getClassLoader().getResourceAsStream(path);
        assertThat(input).as("classpath resource %s", path).isNotNull();
        try (InputStream stream = input; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int length;
            while ((length = stream.read(buffer)) != -1) {
                output.write(buffer, 0, length);
            }
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
