package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 正文与代码字体必须是拉丁子集，不能换回完整版。
 *
 * <p>完整的 InterVariable 是 352 KB，还被 header 以 preload 高优先级拉取，
 * 是首访最大的一笔开销；而它覆盖的 2852 个码点里，西里尔、希腊和上千个符号
 * 在一个中文博客上基本用不到。JetBrains Mono 同理（两个字重共 187 KB，只用于代码块）。
 *
 * <p>三个字体一起裁到拉丁 + 拉丁扩展 A + 通用标点：538,992 -> 119,492 字节。
 * 缺字形时浏览器顺着字体栈回落到 PingFang SC / 系统字体，不会出现豆腐块。</p>
 */
class FontSubsetContractTest {

    @Test
    void latinSubsetsShipInsteadOfTheFullFonts() throws IOException {
        // 子集在，且体积维持在裁过的量级
        assertThat(binary("static/fonts/inter/InterVariable-latin.woff2"))
                .as("Inter 拉丁子集").hasSizeLessThan(120_000);
        assertThat(binary("static/fonts/jetbrains-mono/JetBrainsMono-Regular-latin.woff2"))
                .hasSizeLessThan(40_000);
        assertThat(binary("static/fonts/jetbrains-mono/JetBrainsMono-Bold-latin.woff2"))
                .hasSizeLessThan(40_000);

        // 完整版不应再随 jar 分发
        assertThat(getClass().getClassLoader().getResource("static/fonts/inter/InterVariable.woff2"))
                .as("完整版 InterVariable 不应再打进 jar").isNull();
        assertThat(getClass().getClassLoader()
                .getResource("static/fonts/jetbrains-mono/JetBrainsMono-Regular.woff2")).isNull();
    }

    @Test
    void theStylesheetPointsAtTheSubsetsAndDeclaresTheirRange() throws IOException {
        String css = resource("static/css/blog-fonts.css");

        assertThat(css).contains("InterVariable-latin.woff2");
        assertThat(css).contains("JetBrainsMono-Regular-latin.woff2");
        assertThat(css).contains("JetBrainsMono-Bold-latin.woff2");
        // 声明 unicode-range，超出范围的字符直接走字体栈回落，不必等这个文件
        assertThat(css).contains("unicode-range:");
        // 可变字重必须保住：站点用到 font-weight 850
        assertThat(css).contains("font-weight: 100 900");
    }

    @Test
    void theHeaderDoesNotPreloadTheNowFallbackLatinFont() throws IOException {
        String header = resource("templates/themes/pinghsu/header.html");

        // preload 指向完整版等于把 352 KB 提到最高优先级
        assertThat(header).doesNotContain("@{/fonts/inter/InterVariable-latin.woff2}");
        assertThat(header).doesNotContain("@{/fonts/inter/InterVariable.woff2}");
    }

    @Test
    void theBodyFontUsesOneSiteWideSubsetInsteadOfUpstreamChunks() throws IOException {
        // 上游 97 个分片按 Unicode 范围切，和本站内容不匹配：实测一篇文章只用到
        // 205 个不同汉字却要下 15 个分片共 779 KB（每个真正用到的字摊 3.8 KB），
        // 首页 530 字 / 981 KB，长文 706 字 / 1133 KB。
        // 覆盖全站 2888 个用字的单文件只要 766 KB，一次下完整站复用。
        byte[] site = binary("static/fonts/lxgw-wenkai-screen/files/lxgwwenkaiscreen-site.woff2");
        assertThat(site).as("站点用字子集").hasSizeBetween(300_000, 1_100_000);

        String css = resource("static/fonts/lxgw-wenkai-screen/lxgwwenkaiscreen.css");
        assertThat(css).contains("lxgwwenkaiscreen-site.woff2");
        // 上游 97 个分片的 @font-face 已全部移除：实测无论把站点子集放在最前还是最后，
        // Chrome 都照样把 21 个分片当作已加载的面拉下来（字体与 unicode-range 都已对齐、
        // 页面上真正在覆盖外的只有 1 个 emoji，仍然如此）。留着就是白多下 1.1 MB。
        // 覆盖外的字回落到字体栈里的 PingFang SC / 系统字体，和 Inter 子集一个策略。
        assertThat(css).doesNotContain("lxgwwenkaiscreen-subset-");
        // 数真正的规则（后面跟 "{"），注释里也会出现 at-rule 的字样
        assertThat(css.split("@font-face \\{", -1).length - 1)
                .as("这个文件里应当只剩一条真正的字体声明").isEqualTo(1);
    }

    /**
     * preload 的 URL 必须和 CSS 里 src 的 URL 逐字一致。
     *
     * <p>差一个查询参数就是两个不同的 URL：预载那份没人用，CSS 那份再下一遍，
     * 等于把 800 多 KB 的字体下两次。</p>
     */
    @Test
    void thePreloadUrlMatchesTheOneTheStylesheetRequests() throws IOException {
        String css = resource("static/fonts/lxgw-wenkai-screen/lxgwwenkaiscreen.css");
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("src: url\\('([^']*lxgwwenkaiscreen-site[^']*\\.woff2[^']*)'\\)")
                .matcher(css);
        assertThat(m.find()).as("CSS 里应有站点子集的 src").isTrue();
        String requested = m.group(1);

        // 首选七牛 CDN（服务器出口带宽只有约 4 Mbps），文件名带内容哈希以便长期缓存
        assertThat(requested).matches(
                "https://media\\.example\\.com/blog-static/fonts/lxgwwenkaiscreen-site-[0-9a-f]{10}\\.woff2");
        // CDN 挂了还能退回本站这份
        assertThat(css).contains("url('./files/lxgwwenkaiscreen-site.woff2?v=");

        String header = resource("templates/themes/pinghsu/header.html");
        assertThat(header).as("preload 的 URL 必须与 CSS 首选的 src 一致（%s）", requested)
                .contains("<link rel=\"preload\" href=\"" + requested + "\"");
    }

    /**
     * 字体 CSS 的引用必须带版本号。
     *
     * <p>/fonts/ 在 nginx 上是 max-age=31536000, immutable，而内容哈希只覆盖 /css 与 /js。
     * 原地改这个文件、引用又不带版本号的话，老访客一年内都拿不到新的 @font-face——
     * 却又会被 header 的 preload 拉走一个他根本用不上的字体文件，纯亏。
     * 2026-09-14 就是这么踩的。重新生成字体子集时要连带把版本号一起改。</p>
     */
    @Test
    void theFontStylesheetReferenceCarriesAVersion() throws IOException {
        for (String template : new String[]{
                "templates/themes/pinghsu/header.html",
                "templates/themes/pinghsu/anniversary.html",
                "templates/themes/pinghsu/proverbs.html"}) {
            String source = resource(template);
            assertThat(source).as("%s 引用了字体样式表", template)
                    .contains("lxgwwenkaiscreen.css");
            assertThat(source).as("%s 的字体样式表引用必须带版本号", template)
                    .doesNotContain("lxgwwenkaiscreen.css}")     // Thymeleaf 无参形式
                    .doesNotContain("lxgwwenkaiscreen.css\"");   // 纯 href 无参形式
        }
    }

    private byte[] binary(String path) throws IOException {
        InputStream input = getClass().getClassLoader().getResourceAsStream(path);
        assertThat(input).as("classpath resource %s", path).isNotNull();
        try (InputStream stream = input; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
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
