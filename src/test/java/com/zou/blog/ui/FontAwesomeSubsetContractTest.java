package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 前台用到的每一个 Font Awesome 图标，都必须在自托管子集里有对应规则。
 *
 * <p>子集把字体从 252,232 字节裁到 10,788 字节（4.3%），代价是「漏掉的图标会变成空方块」。
 * 这条测试就是那道闸：新增图标却忘了重新生成子集时，它会失败并点名是哪个图标。
 *
 * <p>页面上两套写法同时存在，且都在用（线上实测无一 tofu）：
 * {@code class="fa fa-xxx"} 走 FA 4.7.0 的 FontAwesome 字体，
 * {@code class="fas|far fa-xxx"} 走 FA 6.4.0 的 Font Awesome 6 Free。
 * 同一个图标名在两套里码点未必相同，所以子集里的 content 规则是
 * {@code .fa.fa-xxx} / {@code .fas.fa-xxx} 这种带上下文的形式，这里也按同样的形式校验。</p>
 */
class FontAwesomeSubsetContractTest {

    private static final Pattern ICON_CLASS = Pattern.compile("class=\"([^\"]*\\bfa[sr]?\\b[^\"]*)\"");

    /** 任意位置出现的 fa-xxx 记号，用来兜住 JS 里拼字符串赋 className 的写法。 */
    private static final Pattern ANY_ICON_TOKEN = Pattern.compile("\\bfa-[a-z0-9-]+");

    /**
     * 不是 Font Awesome 图标的 fa- 前缀类名：编辑器工具栏自定义的。
     *
     * <p>加新图标时若这里报错，先想清楚是该重新生成子集，还是它确实不是 FA 图标。</p>
     */
    private static final java.util.Set<String> NOT_FONT_AWESOME = new java.util.HashSet<>(Arrays.asList(
            "fa-clean-block", "fa-header-1", "fa-header-2", "fa-header-3",
            "fa-header-bigger", "fa-header-smaller", "fa-header-x"));

    /** 这些是样式修饰类，不是图标。 */
    private static final Pattern MODIFIER = Pattern.compile(
            "^fa-(solid|regular|brands|fw|lg|\\d+x|spin|pulse|border|pull-\\w+"
                    + "|rotate-\\d+|flip-\\w+|stack\\w*|inverse|li|ul)$");

    /** 后台仍用完整版 FA 4.7.0，图标来源更杂，不在子集的保障范围内。 */
    private static final String ADMIN_PREFIX = "admin";

    @Test
    void everyFrontEndIconHasARuleInTheSubset() throws IOException {
        String subset = resource("static/css/fontawesome-subset.css");
        List<String> missing = new ArrayList<>();

        for (String[] usage : collectFrontEndIcons()) {
            String selector = usage[0];          // .fa / .fas / .far
            String icon = usage[1];              // fa-search
            String rule = selector + "." + icon + ":before{content:";
            if (!subset.contains(rule)) {
                missing.add(selector + " " + icon);
            }
        }

        assertThat(missing)
                .as("这些图标在子集里没有规则，页面上会变成空方块；重新生成子集即可")
                .isEmpty();
    }

    /**
     * JS 里 {@code icon.className = 'fa ' + (isDark ? 'fa-sun-o' : 'fa-moon-o')} 这种写法
     * 不在 class 属性里，只扫属性会漏。第一版就漏了 fa-sun-o，
     * 结果暗色模式下主题切换按钮是个空圆圈——这条测试专门守这个。
     */
    @Test
    void iconsAssignedFromJavaScriptAreCoveredToo() throws IOException {
        String subset = resource("static/css/fontawesome-subset.css");
        List<String> uncovered = new ArrayList<>();

        for (String token : collectEveryIconToken()) {
            if (NOT_FONT_AWESOME.contains(token) || MODIFIER.matcher(token).matches()) {
                continue;
            }
            // 判断不出上下文，所以只要任一选择器下有规则就算覆盖
            if (!subset.contains("." + token + ":before{content:")) {
                uncovered.add(token);
            }
        }

        assertThat(uncovered)
                .as("这些 fa- 记号在子集里没有任何规则；要么重新生成子集，"
                        + "要么把确实不是 FA 图标的加进 NOT_FONT_AWESOME")
                .isEmpty();
    }

    @Test
    void theSubsetFontsShipWithTheJarAndStaySmall() throws IOException {
        // 裁过的字体应当远小于原始的 150K / 25K / 77K
        assertThat(binary("static/fonts/fontawesome/fa6-solid.woff2")).hasSizeLessThan(30000);
        assertThat(binary("static/fonts/fontawesome/fa6-regular.woff2")).hasSizeLessThan(10000);
        assertThat(binary("static/fonts/fontawesome/fa4.woff2")).hasSizeLessThan(30000);

        String subset = resource("static/css/fontawesome-subset.css");
        // 字体 URL 必须带版本号：/fonts/ 在 nginx 上是一年 immutable，而 CSS 走内容哈希
        // 每次都是新的。文件名不变时，浏览器拿到的是新规则配旧字体——2026-09-14
        // 播放器的上一首/下一首/播放模式三个图标就是这么在手机上画不出来的
        // （画布实测宽度 0.5em，正是缺字形的回落值）。
        for (String font : new String[]{"fa4.woff2", "fa6-solid.woff2", "fa6-regular.woff2"}) {
            assertThat(subset).as("%s 应当被引用", font)
                    .contains("url(../fonts/fontawesome/" + font + "?v=");
            assertThat(subset).as("%s 的引用不应缺版本号", font)
                    .doesNotContain("url(../fonts/fontawesome/" + font + ")");
        }
    }

    @Test
    void frontEndNoLongerPullsFontAwesomeFromACdn() throws IOException {
        for (String template : new String[]{
                "templates/themes/pinghsu/header.html",
                "templates/themes/pinghsu/footer.html",
                "templates/error/400.html"}) {
            assertThat(resource(template)).as("%s", template).doesNotContain("//cdn.bootcdn.net");
        }
        assertThat(resource("templates/themes/pinghsu/header.html"))
                .contains("@{/css/fontawesome-subset.css}");
    }

    /** 前台所有文件里出现过的 fa-xxx 记号，不管出现在哪。 */
    private Set<String> collectEveryIconToken() throws IOException {
        Set<String> tokens = new LinkedHashSet<>();
        for (String root : new String[]{"src/main/resources/templates", "src/main/resources/static/js"}) {
            Path base = Paths.get(root);
            if (!Files.isDirectory(base)) {
                continue;
            }
            Files.walkFileTree(base, new SimpleFileVisitor<Path>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                    String path = file.toString().replace('\\', '/');
                    if (path.contains("/" + ADMIN_PREFIX + "/")) {
                        return FileVisitResult.CONTINUE;
                    }
                    if (!path.endsWith(".html") && !path.endsWith(".js")) {
                        return FileVisitResult.CONTINUE;
                    }
                    Matcher matcher = ANY_ICON_TOKEN.matcher(
                            new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
                    while (matcher.find()) {
                        tokens.add(matcher.group());
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
        }
        assertThat(tokens).as("应当扫描到 fa- 记号").isNotEmpty();
        return tokens;
    }

    /** 返回 {选择器, 图标类} 对，只扫前台。 */
    private List<String[]> collectFrontEndIcons() throws IOException {
        Set<String> seen = new LinkedHashSet<>();
        List<String[]> usages = new ArrayList<>();

        for (String root : new String[]{"src/main/resources/templates", "src/main/resources/static/js"}) {
            Path base = Paths.get(root);
            if (!Files.isDirectory(base)) {
                continue;
            }
            Files.walkFileTree(base, new SimpleFileVisitor<Path>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                    String path = file.toString().replace('\\', '/');
                    if (path.contains("/" + ADMIN_PREFIX + "/")) {
                        return FileVisitResult.CONTINUE;
                    }
                    if (!path.endsWith(".html") && !path.endsWith(".js")) {
                        return FileVisitResult.CONTINUE;
                    }
                    String source = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
                    Matcher matcher = ICON_CLASS.matcher(source);
                    while (matcher.find()) {
                        collect(matcher.group(1), seen, usages);
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
        }
        assertThat(usages).as("应当扫描到前台的图标用法").isNotEmpty();
        return usages;
    }

    private void collect(String classAttribute, Set<String> seen, List<String[]> usages) {
        List<String> tokens = new ArrayList<>();
        for (String token : classAttribute.trim().split("\\s+")) {
            tokens.add(token);
        }
        String selector;
        if (tokens.contains("fas") || tokens.contains("fa-solid")) {
            selector = ".fas";
        } else if (tokens.contains("far") || tokens.contains("fa-regular")) {
            selector = ".far";
        } else if (tokens.contains("fa")) {
            selector = ".fa";
        } else {
            return;
        }
        for (String token : tokens) {
            if (!token.startsWith("fa-") || MODIFIER.matcher(token).matches()) {
                continue;
            }
            String key = selector + " " + token;
            if (seen.add(key)) {
                usages.add(new String[]{selector, token});
            }
        }
    }

    private byte[] binary(String path) throws IOException {
        InputStream input = getClass().getClassLoader().getResourceAsStream(path);
        assertThat(input).as("classpath resource %s", path).isNotNull();
        try (InputStream stream = input; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int length;
            while ((length = stream.read(buffer)) != -1) {
                output.write(buffer, 0, length);
            }
            return output.toByteArray();
        }
    }

    private String resource(String path) throws IOException {
        return new String(binary(path), StandardCharsets.UTF_8);
    }
}
