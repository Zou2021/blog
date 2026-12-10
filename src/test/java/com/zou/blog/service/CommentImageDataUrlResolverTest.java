package com.zou.blog.service;

import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommentImageDataUrlResolverTest {

    @Test
    void allowsTwentyMibPerImageWithoutAConflictingTotalLimit() {
        assertEquals(20 * 1024 * 1024,
                CommentImageDataUrlResolver.MAX_IMAGE_BYTES);
        assertEquals(
                CommentImageDataUrlResolver.MAX_IMAGES
                        * CommentImageDataUrlResolver.MAX_IMAGE_BYTES,
                CommentImageDataUrlResolver.MAX_TOTAL_IMAGE_BYTES);
    }

    @Test
    void rejectsAnImageLargerThanTwentyMib() {
        byte[] oversizedPng = new byte[
                CommentImageDataUrlResolver.MAX_IMAGE_BYTES + 1];
        oversizedPng[0] = (byte) 0x89;
        oversizedPng[1] = 0x50;
        oversizedPng[2] = 0x4E;
        oversizedPng[3] = 0x47;
        oversizedPng[4] = 0x0D;
        oversizedPng[5] = 0x0A;
        oversizedPng[6] = 0x1A;
        oversizedPng[7] = 0x0A;

        CommentImageDataUrlResolver resolver = new CommentImageDataUrlResolver() {
            @Override
            byte[] downloadTrustedImage(java.net.URI uri) {
                return oversizedPng;
            }
        };

        CommentImageDataUrlResolver.ImageInputException exception = assertThrows(
                CommentImageDataUrlResolver.ImageInputException.class,
                () -> resolver.resolveAll(Collections.singletonList(
                        "https://assets.example.com/comments/too-large.png")));

        assertEquals("ZXFHQ_IMAGE_TOO_LARGE", exception.getErrorCode());
    }

    @Test
    void acceptsExactOwnerControlledHttpsImageHosts() {
        assertTrue(CommentImageDataUrlResolver.isTrustedImageUrl(
                "https://media.example.com/comments/2026/photo.JPG"));
        assertTrue(CommentImageDataUrlResolver.isTrustedImageUrl(
                "https://assets.example.com/upload/comment.webp?version=2"));
        assertTrue(CommentImageDataUrlResolver.isTrustedImageUrl(
                "https://assets.example.com:443/a.png"));
    }

    @Test
    void rejectsLookalikeHostsAndUnsafeUrlForms() {
        assertFalse(CommentImageDataUrlResolver.isTrustedImageUrl(
                "http://media.example.com/a.png"));
        assertFalse(CommentImageDataUrlResolver.isTrustedImageUrl(
                "https://media.example.com.evil.example/a.png"));
        assertFalse(CommentImageDataUrlResolver.isTrustedImageUrl(
                "https://media.example.com@evil.example/a.png"));
        assertFalse(CommentImageDataUrlResolver.isTrustedImageUrl(
                "https://assets.example.com:8443/a.png"));
        assertFalse(CommentImageDataUrlResolver.isTrustedImageUrl(
                "https://assets.example.com/a.png#fragment"));
        assertFalse(CommentImageDataUrlResolver.isTrustedImageUrl(
                "https://example.com/a.png"));
    }

    @Test
    void keepsDogetuRestrictedToCanonicalStickerPath() {
        assertTrue(CommentImageDataUrlResolver.isTrustedImageUrl(
                "https://www.dogetu.com/data/doutula/"
                        + "0123456789abcdef0123456789abcdef.gif"));
        assertFalse(CommentImageDataUrlResolver.isTrustedImageUrl(
                "https://www.dogetu.com/other/a.png"));
        assertFalse(CommentImageDataUrlResolver.isTrustedImageUrl(
                "https://www.dogetu.com/data/doutula/"
                        + "0123456789abcdef0123456789abcdef.gif?x=1"));
    }

    @Test
    void downloadsTheDirectFileForALegacyStickerWithoutFollowingRedirects() {
        String filename = "0123456789abcdef0123456789abcdef.gif";
        String direct = "https://www.dogetu.com/dogetu/images/emo_d/" + filename;
        CommentImageDataUrlResolver resolver = new CommentImageDataUrlResolver() {
            @Override
            byte[] downloadTrustedImage(java.net.URI uri) {
                assertEquals(direct, uri.toString());
                // Some upstream files carry a GIF name but contain a PNG.
                return new byte[]{(byte) 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a};
            }
        };
        List<String> data = resolver.resolveAll(Collections.singletonList(
                "https://www.dogetu.com/data/doutula/" + filename));
        assertTrue(data.get(0).startsWith("data:image/png;base64,"));
    }

    @Test
    void extractsOnlyTrustedSourcesWithoutChangingCaseSensitivePaths() {
        String content = "<img src=\"https://media.example.com/Photo/A.JPG\">"
                + "<img src=&quot;https://assets.example.com/a.webp?x=1&quot;>"
                + " https://example.com/not-allowed.png "
                + "https://media.example.com/Photo/A.JPG";

        List<String> urls = CommentImageDataUrlResolver
                .extractTrustedImageUrls(content, 4);

        assertEquals(2, urls.size());
        assertEquals("https://media.example.com/Photo/A.JPG", urls.get(0));
        assertEquals("https://assets.example.com/a.webp?x=1", urls.get(1));
    }

    @Test
    void trustedSourceContinuesThroughSignatureValidationAndBase64Encoding() {
        CommentImageDataUrlResolver resolver = new CommentImageDataUrlResolver() {
            @Override
            byte[] downloadTrustedImage(java.net.URI uri) {
                return new byte[]{
                        (byte) 0x89, 0x50, 0x4E, 0x47,
                        0x0D, 0x0A, 0x1A, 0x0A,
                        0x01, 0x02, 0x03};
            }
        };

        List<String> dataUrls = resolver.resolveAll(Collections.singletonList(
                "https://media.example.com/comments/a.png"));

        assertEquals(1, dataUrls.size());
        assertTrue(dataUrls.get(0).startsWith("data:image/png;base64,"));
        assertThrows(
                CommentImageDataUrlResolver.ImageInputException.class,
                () -> resolver.resolveAll(Collections.singletonList(
                        "https://media.example.com.evil.example/a.png")));
    }
}
