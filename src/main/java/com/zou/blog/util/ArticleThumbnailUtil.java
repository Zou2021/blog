package com.zou.blog.util;

import java.util.concurrent.ThreadLocalRandom;

/** Generates URLs for the built-in article thumbnail collection. */
public final class ArticleThumbnailUtil {

    static final int MIN_IMAGE_NUMBER = 1;
    static final int MAX_IMAGE_NUMBER = 200;
    private static final String BASE_URL = "/img/";

    private ArticleThumbnailUtil() {
    }

    public static String randomThumbnailUrl() {
        int imageNumber = ThreadLocalRandom.current().nextInt(
                MIN_IMAGE_NUMBER, MAX_IMAGE_NUMBER + 1);
        return thumbnailUrl(imageNumber);
    }

    static String thumbnailUrl(int imageNumber) {
        if (imageNumber < MIN_IMAGE_NUMBER || imageNumber > MAX_IMAGE_NUMBER) {
            throw new IllegalArgumentException("文章缩略图编号必须在1到200之间");
        }
        return BASE_URL + "bg" + (imageNumber % 5 == 0 ? "" : imageNumber % 5) + ".jpg";
    }
}
