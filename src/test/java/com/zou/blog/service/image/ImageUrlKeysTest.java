package com.zou.blog.service.image;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ImageUrlKeysTest {

    private static final String DOMAIN = "https://media.example.com";

    @Test
    void extractsKeysFromMarkdownHtmlAndEncodedChineseNames() {
        String text = "![](https://media.example.com/img/a.png)\n"
                + "<img src=\"https://media.example.com/img/zxf-hq/mine.jpg?imageMogr2/thumbnail/720x\">\n"
                + "![](https://media.example.com/img/%E5%BE%AE%E4%BF%A1%E5%9B%BE%E7%89%87_1.png)\n"
                + "![](//NIU.blog.example.com/img/b.webp#frag) 转义过的 https://media.example.com/img/c.png\\\n"
                + "别的目录 https://media.example.com/blog_cover/1.jpg 别的域名 https://assets.example.com/img/x.png";

        assertThat(ImageUrlKeys.extract(text, DOMAIN, "img/"))
                .containsExactly("img/a.png", "img/zxf-hq/mine.jpg", "img/微信图片_1.png", "img/b.webp", "img/c.png");
    }

    @Test
    void plusSignInAKeyStaysAPlus() {
        assertThat(ImageUrlKeys.extract("https://media.example.com/img/a+b%20c.png", DOMAIN, "img/"))
                .containsExactly("img/a+b c.png");
    }

    @Test
    void urlEncodesEachSegmentButKeepsSlashes() {
        assertThat(ImageUrlKeys.toUrl(DOMAIN + "/", "img/zxf-hq/微信 图.png"))
                .isEqualTo("https://media.example.com/img/zxf-hq/%E5%BE%AE%E4%BF%A1%20%E5%9B%BE.png");
        assertThat(ImageUrlKeys.toUrl(DOMAIN, "img/5a8f4c61-f1cc.png"))
                .isEqualTo("https://media.example.com/img/5a8f4c61-f1cc.png");
    }
}
