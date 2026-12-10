package com.zou.blog.ui;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.assertj.core.api.Assertions.assertThat;

/** 2026-09-23 第四轮：页面体积与第三方依赖的约定。 */
class PageWeightContractTest {

    private static final Path RES = Paths.get("src/main/resources");

    /** 两种赞赏码直接展示，接近视口时加载站内裁好的方形 PNG。 */
    @Test
    void rewardCodesAreVisibleAndUseCroppedLazyImages() throws IOException {
        Element reward = Jsoup.parse(read("templates/components/article.html")).selectFirst("section.post-reward");
        assertThat(reward.select("button, [hidden], [data-src]")).isEmpty();
        assertThat(reward.select("img")).hasSize(2);
        for (Element code : reward.select("img")) {
            assertThat(code.attr("loading")).isEqualTo("lazy");
            assertThat(code.attr("width")).isEqualTo(code.attr("height"));
            String source = code.attr("th:src");
            assertThat(source).isIn("@{/img/reward/alipay.png}", "@{/img/reward/wechat.png}");
            BufferedImage image = ImageIO.read(RES.resolve("static" + source.substring(2, source.length() - 1)).toFile());
            assertThat(image.getWidth()).isEqualTo(Integer.parseInt(code.attr("width")));
            assertThat(image.getHeight()).isEqualTo(Integer.parseInt(code.attr("height")));
        }
    }

    /** jsDelivr 在国内首字节约 1 秒；mermaid 走自己的七牛副本。niu 域名有防盗链，子模块会被拦，所以用 assets.example.com。 */
    @Test
    void mermaidAndEditorsDoNotDependOnJsDelivr() throws IOException {
        String mermaid = read("static/js/article-mermaid.js");
        assertThat(mermaid).contains("'https://assets.example.com/static-lib/mermaid@11.17.2/dist/mermaid.esm.min.mjs'")
                .doesNotContain("cdn.jsdelivr.net/npm/mermaid");
        assertThat(new String(Files.readAllBytes(Paths.get("../tools/upload-static-libs.sh")), StandardCharsets.UTF_8))
                .contains("fetch_npm mermaid 11.17.2")
                .contains("*.mjs) echo text/javascript;;");
        for (String editor : new String[]{"admin_new_article", "admin_edit_article", "admin_new_page", "admin_edit_page"}) {
            assertThat(read("templates/admin/" + editor + ".html")).as(editor).contains("spellChecker: false,");
        }
    }

    @Test
    void lovePageBackgroundIsAnImageWithAnOptionalVideoOnTheCdn() throws IOException {
        String love = read("templates/themes/pinghsu/zxf-hq.html");
        assertThat(love).doesNotContain("bg1.gif")
                .contains("https://media.example.com/blog-static/zxf-hq/bg1-loop-");
        // 底图必须是普通 <img>：09-23 直接用 <video> 当首图，部分手机浏览器（微信、iOS）整块不显示
        int image = love.indexOf("<img class=\"title-bg\" src=\"https://media.example.com/blog-static/zxf-hq/bg1-poster-");
        int video = love.indexOf("<video class=\"title-bg title-bg-video\"");
        assertThat(image).isGreaterThan(0);
        assertThat(video).isGreaterThan(image);
        // 视频不自动出现：没开始播放前是透明的，播不了就移除
        assertThat(love.substring(video, love.indexOf("</video>", video))).doesNotContain("autoplay").doesNotContain("poster=");
        assertThat(love).contains("video.addEventListener('playing'").contains("started.catch(drop)").contains("MicroMessenger");
        String css = read("static/css/lovehq.css");
        assertThat(css).contains(".title .title-bg {").contains(".title .title-bg-video {\n    opacity: 0;")
                .contains(".title .title-bg-video.is-playing {\n    opacity: 1;");
        assertThat(Files.exists(RES.resolve("static/img/bg1.gif"))).isFalse();
    }

    @Test
    void navigationRevealsAtDomReadinessWithoutWaitingForFonts() throws IOException {
        assertThat(read("static/js/site-navigation.js")).contains("DOMContentLoaded").doesNotContain("document.fonts.ready");
    }

    private static String read(String path) throws IOException {
        return new String(Files.readAllBytes(RES.resolve(path)), StandardCharsets.UTF_8).replace("\r\n", "\n");
    }
}
