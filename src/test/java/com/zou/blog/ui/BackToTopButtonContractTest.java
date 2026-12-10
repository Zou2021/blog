package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;

class BackToTopButtonContractTest {

    @Test
    void publicPagesLoadOneSharedBackToTopStyle() throws IOException {
        String footer = readResource("templates/themes/pinghsu/footer.html");
        String anniversary = readResource("templates/themes/pinghsu/anniversary.html");
        String proverbs = readResource("templates/themes/pinghsu/proverbs.html");

        assertTrue(footer.contains("/css/back-to-top.css"));
        assertTrue(anniversary.contains("@{/css/back-to-top.css}"));
        assertTrue(proverbs.contains("@{/css/back-to-top.css}"));

        for (String template : Arrays.asList("index.html", "archives.html", "page-category.html",
                "links.html", "post.html", "page.html")) {
            String content = readResource("templates/themes/pinghsu/" + template);
            assertTrue(content.contains("themes/pinghsu/footer"), template);
        }
    }

    @Test
    void everyDeclaredControlUsesTheSameAccessibleIconButtonContract() throws IOException {
        List<String> templates = Arrays.asList(
                "templates/themes/pinghsu/archives.html",
                "templates/themes/pinghsu/page-category.html",
                "templates/themes/pinghsu/links.html",
                "templates/themes/pinghsu/post.html",
                "templates/themes/pinghsu/anniversary.html",
                "templates/themes/pinghsu/proverbs.html"
        );

        for (String template : templates) {
            String content = readResource(template);
            assertTrue(content.contains("class=\"back-to-top\""), template);
            assertTrue(content.contains("type=\"button\" aria-label=\"返回顶部\""), template);
            if (template.endsWith("/anniversary.html") || template.endsWith("/proverbs.html")) {
                assertTrue(content.contains("class=\"fa fa-chevron-up\" aria-hidden=\"true\""), template);
            } else {
                assertTrue(content.contains("class=\"back-top-glyph\" aria-hidden=\"true\""), template);
            }
        }

        String footer = readResource("templates/themes/pinghsu/footer.html");
        assertFalse(footer.contains("button.setAttribute('title', '返回顶部')"));
        assertTrue(footer.contains("glyph.className = 'back-top-glyph'"));
    }

    @Test
    void sharedStyleCoversInteractionThemesMobileAndUserPreferences() throws IOException {
        String stylesheet = readResource("static/css/back-to-top.css");

        assertTrue(stylesheet.contains("border-radius: 50% !important;"));
        assertTrue(stylesheet.contains("clamp(44px, 3.4vw, 48px)"));
        assertTrue(stylesheet.contains(".back-top-glyph"));
        assertTrue(stylesheet.contains(".back-to-top > i.fa-chevron-up"));
        assertFalse(stylesheet.contains("):hover"));
        assertFalse(stylesheet.contains(".back-to-top:active:not(.article-speed-action)"));
        assertTrue(stylesheet.contains("):focus-visible"));
        assertTrue(stylesheet.contains("body.article-tools-page #scroll-to-top-btn"));
        assertTrue(stylesheet.contains("html[data-blog-theme=\"dark\"]"));
        assertTrue(stylesheet.contains("env(safe-area-inset-bottom)"));
        assertTrue(stylesheet.contains("@media (prefers-reduced-motion: reduce)"));
        assertTrue(stylesheet.contains("@media (prefers-reduced-transparency: reduce)"));
        assertTrue(stylesheet.contains("body.air-modal-open :is(.back-to-top"));
    }

    @Test
    void anniversaryKeepsSharedBehaviorButUsesItsOwnRomanticVisualTokens() throws IOException {
        String anniversary = readResource("templates/themes/pinghsu/anniversary.html");

        assertTrue(anniversary.contains("body.anniversary-page {"));
        assertTrue(anniversary.contains("--back-top-radius: var(--radius-full);"));
        assertTrue(anniversary.contains("--back-top-icon: var(--color-primary-600);"));
        assertTrue(anniversary.contains("rgba(190, 24, 93, 0.15)"));
        assertTrue(anniversary.contains("html body.anniversary-page #backToTop:focus-visible"));
        assertTrue(anniversary.contains("html[data-blog-theme=\"dark\"] body.anniversary-page"));
        assertTrue(anniversary.contains("env(safe-area-inset-bottom)"));
        assertTrue(anniversary.contains("@media (prefers-reduced-transparency: reduce)"));
    }

    private String readResource(String path) throws IOException {
        if (path.startsWith("templates/")) return TemplateResources.read(path);
        InputStream input = Thread.currentThread().getContextClassLoader().getResourceAsStream(path);
        if (input == null) {
            throw new IOException("Missing test resource: " + path);
        }

        try (InputStream stream = input; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int read;
            while ((read = stream.read(buffer)) != -1) {
                output.write(buffer, 0, read);
            }
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
