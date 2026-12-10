package com.zou.blog.util;

import com.zou.blog.model.dto.MaydayConst;
import org.springframework.util.StringUtils;

import javax.servlet.http.Cookie;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 站点主题。后台「外观 → 主题」里选择，前台与后台同时生效。
 *
 * <p>每套主题是 {@code templates/themes/<id>/} 下一套独立模板 + {@code static/css/themes/<id>/} 下一套独立样式，
 * 页面结构、排版、组件样式各不相同；功能组件（评论、表情包、AI 助手、弹幕、天气……）的 DOM 契约由
 * {@code templates/components/} 里的共享片段保证，所以脚本全部复用。某套主题没有的页面（烟花、纪念日等自定义页）
 * 回退到云笺（pinghsu）的模板。</p>
 *
 * <p>预览：任意页面带 {@code ?theme=paper} 会把该主题记进本次会话的 Cookie，只对当前浏览器生效，
 * 不改站点设置；{@code ?theme=off} 清掉预览。</p>
 */
public final class BlogTheme {

    /** mayday_options 里的键。 */
    public static final String OPTION_KEY = "blog_theme";
    public static final String PREVIEW_PARAM = "theme";
    public static final String PREVIEW_COOKIE = "blog_theme_preview";
    public static final String PREVIEW_OFF = "off";
    /** 请求属性：本次请求实际渲染的主题（BlogThemeModelAdvice 写入，BaseController#render 读取）。 */
    public static final String REQUEST_ATTRIBUTE = "blogTheme";

    /** 云笺：原样式，蓝紫渐变、玻璃卡片、顶部导航 + 右侧小组件。 */
    public static final String PINGHSU = "pinghsu";
    /** 纸墨：排版驱动的极简编辑风，单栏阅读、带日期栏的目录、左侧目录轨。 */
    public static final String PAPER = "paper";
    /** 画报：左侧固定侧栏、封面大网格、通栏文章 hero、时间线归档。 */
    public static final String PICTORIAL = "pictorial";
    /** 格致：便当格布局，悬浮胶囊导航，首页是信息瓦片拼图，手机端底部标签栏。 */
    public static final String BENTO = "bento";
    /** 星河：参考 ThriveX 的沉浸式首屏（星空 + 波浪分隔）、斜切封面文章卡、右侧个人资料栏。 */
    public static final String GALAXY = "galaxy";
    /** 流萤：参考 Astro Firefly 主题（seasir.top）——通栏大图 + 波浪、三栏布局（左资料/分类/标签，右时钟/统计/日历），双列封面卡片。 */
    public static final String FIREFLY = "firefly";
    /** 青简：独立保存的编辑式阅读主题，紧凑导语、清晰正文与青绿工作台。 */
    public static final String JOURNAL = "journal";
    public static final String DEFAULT = PINGHSU;

    private static final List<String> IDS = Collections.unmodifiableList(Arrays.asList(PINGHSU, PAPER, PICTORIAL, BENTO, GALAXY, FIREFLY, JOURNAL));
    private static final Map<String, Boolean> TEMPLATE_PRESENT = new ConcurrentHashMap<>();

    private BlogTheme() {
    }

    public static List<String> ids() {
        return IDS;
    }

    public static boolean isValid(String id) {
        return id != null && IDS.contains(id);
    }

    public static String displayName(String id) {
        if (PAPER.equals(id)) {
            return "纸墨";
        }
        if (PICTORIAL.equals(id)) {
            return "画报";
        }
        if (BENTO.equals(id)) {
            return "格致";
        }
        if (GALAXY.equals(id)) {
            return "星河";
        }
        if (FIREFLY.equals(id)) {
            return "流萤";
        }
        if (JOURNAL.equals(id)) {
            return "青简";
        }
        return "云笺";
    }

    /** 站点设置里启用的主题；没设或设了不认识的值都按云笺。 */
    public static String configured() {
        String value = MaydayConst.OPTIONS == null ? null : MaydayConst.OPTIONS.get(OPTION_KEY);
        return isValid(value) ? value : DEFAULT;
    }

    /**
     * 本次请求实际渲染的主题：URL 预览参数 > 预览 Cookie > 站点设置。
     * 带了预览参数就把它写进会话 Cookie（response 为 null 时只读不写）。
     */
    public static String resolve(HttpServletRequest request, HttpServletResponse response) {
        if (request == null) {
            return configured();
        }
        String requested = request.getParameter(PREVIEW_PARAM);
        if (requested != null) {
            if (isValid(requested)) {
                writePreviewCookie(response, requested, -1);
                return requested;
            }
            if (PREVIEW_OFF.equals(requested) || !StringUtils.hasText(requested)) {
                writePreviewCookie(response, "", 0);
                return configured();
            }
        }
        Cookie[] cookies = request.getCookies();
        if (cookies != null) {
            for (Cookie cookie : cookies) {
                if (PREVIEW_COOKIE.equals(cookie.getName()) && isValid(cookie.getValue())) {
                    return cookie.getValue();
                }
            }
        }
        return configured();
    }

    /**
     * 某个页面在该主题下的模板路径；主题没有这个页面就回退到云笺。
     * 模板存在与否按 classpath 查一次后缓存（打包后不会变）。
     */
    public static String templateFor(String theme, String pageName) {
        String id = isValid(theme) ? theme : DEFAULT;
        if (!PINGHSU.equals(id)) {
            String candidate = "themes/" + id + "/" + pageName;
            if (TEMPLATE_PRESENT.computeIfAbsent(candidate, BlogTheme::templateExists)) {
                return candidate;
            }
        }
        return "themes/" + PINGHSU + "/" + pageName;
    }

    private static boolean templateExists(String template) {
        return BlogTheme.class.getClassLoader().getResource("templates/" + template + ".html") != null;
    }

    private static void writePreviewCookie(HttpServletResponse response, String value, int maxAge) {
        if (response == null) {
            return;
        }
        Cookie cookie = new Cookie(PREVIEW_COOKIE, value);
        cookie.setPath("/");
        cookie.setMaxAge(maxAge);
        cookie.setHttpOnly(true);
        response.addCookie(cookie);
    }
}
