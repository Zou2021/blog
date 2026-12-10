package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 自定义页不能再直接引用别人的站点资源：
 * <ul>
 *   <li>/fireworks 原来不带版本号引用 npm.elemecdn.com 上的 ethan4116-blog——对方一发新版就改掉站内执行的脚本，境外访问还会超时；</li>
 *   <li>/postgraduate 的背景原来是百度图片搜索的代理地址，2026-09 起返回 400，背景一直是空的。</li>
 * </ul>
 */
class ThirdPartyAssetContractTest {

    private static final Path RESOURCES = Paths.get("src/main/resources");

    @Test
    void fireworksLoadsThePinnedSelfHostedCopy() throws IOException {
        String page = read("templates/themes/pinghsu/fireworks.html");
        assertThat(page).doesNotContain("elemecdn.com");
        for (String file : new String[]{"reset.min.css", "style.css", "fscreen.js", "stage.js", "math.js"}) {
            assertThat(page).contains("https://assets.example.com/static-lib/ethan4116-blog@1.3.7/lib/effect/fireworks/" + file);
        }
        assertThat(page).contains("@{/plugins/fireworks/settings.js}", "@{/js/fireworks-startup.js}");
        assertThat(read("static/plugins/fireworks/LICENSE.txt")).contains("Apache License", "Version 2.0");
        assertThat(read("static/plugins/fireworks/settings.js")).contains("window.BlogFireworks.start(init,");
        assertThat(read("../../../../tools/upload-static-libs.sh")).contains("fetch_npm ethan4116-blog 1.3.7");
    }

    @Test
    void postgraduateBackgroundsLiveOnTheBlogBucket() throws IOException {
        String page = read("templates/themes/pinghsu/postgraduate.html");
        String css = read("static/css/extracted/pinghsu-postgraduate.css");
        assertThat(page + css).doesNotContain("gimg2.baidu.com");
        assertThat(page).contains("https://media.example.com/blog-static/postgraduate/bg-61a1cf3ca7.png")
                .contains("https://media.example.com/blog-static/postgraduate/bg-b4608dcdea.jpg");
        assertThat(css).contains("https://media.example.com/blog-static/postgraduate/bg-61a1cf3ca7.png");
    }

    private static String read(String relative) throws IOException {
        return new String(Files.readAllBytes(RESOURCES.resolve(relative)), StandardCharsets.UTF_8);
    }
}
