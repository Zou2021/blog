package com.zou.blog.util;

import com.zou.blog.service.CommentImageDataUrlResolver;
import com.zou.blog.service.impl.aicomment.AiCommentContent;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;

class DogetuStickerUrlTest {
    private static final String HASH = "0123456789abcdef0123456789abcdef";
    private static final String LEGACY = "https://www.dogetu.com/data/doutula/" + HASH + ".gif";
    private static final String CURRENT = "https://www.dogetu.com/dogetu/images/emo_d/" + HASH + ".gif";
    private static final String TOKEN = "[:sticker:" + HASH + ":gif:]";

    @Test
    void currentLegacyAndMarkerShareTheDirectFileAddress() {
        assertEquals(CURRENT, DogetuStickerUrl.canonical(CURRENT));
        assertEquals(CURRENT, DogetuStickerUrl.canonical(LEGACY));
        assertEquals(CURRENT, DogetuStickerUrl.canonical(CURRENT.replace(".com/", ".com:443/")));
        assertEquals(CURRENT, DogetuStickerUrl.fromToken(HASH, "GIF"));
        for (String url : Arrays.asList(CURRENT + "?size=1", CURRENT + "#a",
                CURRENT.replace("https:", "http:"), CURRENT.replace(".com/", ".com:8443/"),
                CURRENT.replace("www.", "someone@www."), CURRENT.replace(".com/", ".com.example/"),
                CURRENT.replace("/emo_d/", "/emo_d/../"), CURRENT.replace("/emo_d/", "/%65mo_d/"),
                CURRENT.replace(HASH, "short"), CURRENT.replace(".gif", ".html"))) {
            assertNull(DogetuStickerUrl.canonical(url), url);
        }
        assertNull(DogetuStickerUrl.fromToken(HASH, "svg"));
    }

    @Test
    void oldEscapedHtmlNewSubmissionsAndStoredMarkersRenderForWebAndMail() {
        String stored = CommentContentHtml.sanitizeSubmission("<img src=\"" + CURRENT + "\" onclick=\"ignored()\">");
        assertTrue(stored.startsWith("<img"));
        assertFalse(stored.contains("onclick"));
        for (String content : Arrays.asList(stored, TOKEN, "&amp;lt;img src=&amp;quot;" + LEGACY + "&amp;quot;&amp;gt;")) {
            Element web = Jsoup.parseBodyFragment(CommentContentHtml.normalizeStoredHtml(content)).selectFirst("img");
            assertNotNull(web);
            assertEquals(CURRENT, web.attr("src"));
            Element mail = Jsoup.parseBodyFragment(CommentContentHtml.normalizeForEmail(content)).selectFirst("img.email-sticker");
            assertNotNull(mail);
            assertEquals(CURRENT, mail.attr("src"));
            assertEquals("200", mail.attr("width"));
        }
        assertTrue(Jsoup.parseBodyFragment(CommentContentHtml.normalizeStoredHtml("<pre><code>" + TOKEN + "</code></pre>"))
                .select("img").isEmpty());
    }

    @Test
    void bothAiDescriptionAndImageInputsResolveLegacyReferences() {
        String html = "<img src=\"" + LEGACY + "\">";
        assertEquals("[评论图片:" + CURRENT + "]", AiCommentContent.cleanHtmlForAi(html, Collections.emptySet()));
        assertEquals("[表情图片:" + CURRENT + "]", AiCommentContent.cleanHtmlForAi(TOKEN, Collections.emptySet()));
        assertEquals(Collections.singletonList(CURRENT),
                CommentImageDataUrlResolver.extractTrustedImageUrls(TOKEN + " " + html + " " + CURRENT, 4));
    }
}
