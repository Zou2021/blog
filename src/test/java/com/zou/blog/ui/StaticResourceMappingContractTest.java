package com.zou.blog.ui;

import com.zou.blog.config.WebMvcConfig;
import org.junit.jupiter.api.Test;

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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 模板里引用的每一个静态资源，都必须能通过 {@link WebMvcConfig#STATIC_PREFIXES}
 * 落到一个真实存在的 classpath 文件上。
 *
 * <p>这条测试是为一次真实事故加的。2026-09-11 把 Boot 默认的 {@code /**} 静态映射
 * 换成按前缀显式挂载时，location 写成了 {@code classpath:/static/} —— 而 Spring 会先把
 * {@code /plugins/} 前缀剥掉再拼接，正确的应该是 {@code classpath:/static/plugins/}。
 * 结果线上 51/54 个静态资源 404，页面完全没有样式，只能回滚。
 *
 * <p>那次事故里，单元测试全绿、打包冒烟也通过——因为没有任何一条测试真正把
 * 「URL 前缀」和「磁盘位置」这两者对起来验证过。</p>
 */
class StaticResourceMappingContractTest {

    /** 只检查确实是静态文件的引用；业务路由（/post/xxx 之类）不在此列。 */
    private static final Pattern ASSET_REFERENCE = Pattern.compile(
            "(?:th:href|th:src)=\"@\\{(/[^(){}\"]+?\\.(?:css|js|mjs|png|jpe?g|gif|svg|webp|ico|woff2?))"
                    + "(?:\\([^)]*\\))?\\}\"");

    /** static/ 根层零散文件用带通配的模式挂载，这里单独认。 */
    private static final Pattern ROOT_FILE = Pattern.compile("^/[^/]+\\.(html|ico|png|json|txt|xml)$");

    @Test
    void everyAssetReferencedByATemplateResolvesThroughThePrefixTable() throws IOException {
        Set<String> references = collectAssetReferences();
        assertThat(references).as("应当扫描到模板里的静态资源引用").isNotEmpty();

        List<String> unresolved = new ArrayList<>();
        for (String url : references) {
            if (!resolves(url)) {
                unresolved.add(url);
            }
        }
        assertThat(unresolved)
                .as("这些引用在 STATIC_PREFIXES 里找不到对应文件，上线就是 404")
                .isEmpty();
    }

    @Test
    void everyPrefixPointsAtADirectoryThatActuallyExists() {
        for (Map.Entry<String, String> entry : WebMvcConfig.STATIC_PREFIXES.entrySet()) {
            assertThat(getClass().getClassLoader().getResource(entry.getValue()))
                    .as("前缀 %s 指向的 %s 不存在", entry.getKey(), entry.getValue())
                    .isNotNull();
        }
    }

    @Test
    void prefixAndLocationEndWithTheSameSegment() {
        // 这正是那次事故的形状：/plugins/** 配 classpath:/static/
        for (Map.Entry<String, String> entry : WebMvcConfig.STATIC_PREFIXES.entrySet()) {
            String prefix = entry.getKey();          // 形如 /plugins/
            String location = entry.getValue();      // 形如 static/plugins/
            if ("/static/".equals(prefix) || "/source/".equals(prefix)) {
                continue;                            // 这两条是刻意的别名映射
            }
            String segment = prefix.substring(1);    // plugins/
            assertThat(location)
                    .as("前缀 %s 的 location 必须以 %s 结尾，否则 Spring 剥掉前缀后会拼错", prefix, segment)
                    .endsWith(segment);
        }
    }

    private boolean resolves(String url) {
        for (Map.Entry<String, String> entry : WebMvcConfig.STATIC_PREFIXES.entrySet()) {
            if (url.startsWith(entry.getKey())) {
                String remainder = url.substring(entry.getKey().length());
                return getClass().getClassLoader().getResource(entry.getValue() + remainder) != null;
            }
        }
        if (ROOT_FILE.matcher(url).matches()) {
            return getClass().getClassLoader().getResource("static" + url) != null;
        }
        return false;
    }

    private Set<String> collectAssetReferences() throws IOException {
        Set<String> found = new LinkedHashSet<>();
        Path templates = Paths.get("src/main/resources/templates");
        assertThat(Files.isDirectory(templates)).as("模板目录 %s", templates).isTrue();

        Files.walkFileTree(templates, new SimpleFileVisitor<Path>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                if (file.toString().endsWith(".html")) {
                    String source = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
                    Matcher matcher = ASSET_REFERENCE.matcher(source);
                    while (matcher.find()) {
                        found.add(matcher.group(1));
                    }
                }
                return FileVisitResult.CONTINUE;
            }
        });
        return found;
    }
}
