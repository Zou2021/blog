package com.zou.blog.util;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 给七牛图床的图片补上实时处理参数。
 *
 * <p>文章封面早已在模板里带了 imageMogr2 参数，但正文和评论里手贴的图是原始 URL：
 * 留言板上一张 5K2A7098.jpg 就是 32.9 MB，手机原图 9.2 MB。同一张图加上参数后
 * 通常只剩几十 KB，且七牛按 Accept 回 webp，不需要重新上传任何文件。</p>
 *
 * <p>只改渲染输出，不动库里存的原文，因此随时可以撤掉。</p>
 */
public final class QiniuImageUrl {

    /**
     * 正文里的图按 1080 宽足够铺满内容区；quality 78 与封面用的 75 接近。
     *
     * <p>结尾的 ignore-error/1 必不可少：七牛对超过大小上限的原图直接拒绝处理，
     * 返回 {@code {"error":"File too large..."}} 和 400。留言板上那张 34 MB 的
     * 5K2A7098.jpg 就是这种情况，不加这个参数图片会直接裂掉。加上之后压得动的
     * 照常压，压不动的退回原图，至少能显示。</p>
     */
    private static final String PARAMS =
            "?imageMogr2/thumbnail/1080x/quality/78/format/webp/ignore-error/1";

    private static final String AVATAR_PARAMS =
            "?imageMogr2/thumbnail/120x/quality/80/format/webp/ignore-error/1";

    /**
     * 评论里的照片在列表里最多显示 220～320px 宽（各主题、手机 / 电脑），1080 宽对它们太大：一张 130～160 KB。
     * 另给 480 / 720 两档，按屏幕挑；1080 那档仍是 src，点开大图的预览读的就是 src。
     */
    private static final int[] COMMENT_WIDTHS = {480, 720, 1080};
    private static final String COMMENT_SIZES = "(max-width: 768px) 240px, 320px";

    private static final Pattern IMG_SRC = Pattern.compile(
            "(?i)(<img\\b[^>]*?\\bsrc\\s*=\\s*[\"\'])(https?://[^\"\'\\s>]+)([\"\'])");

    /**
     * 外站图片：早年从 CSDN 搬来的文章里有 190 张 img-blog.csdnimg.cn 的图（36 篇），CSDN 按 Referer 防盗链，
     * 从本站打开一律 403、整篇文章的图全裂；不带 Referer 时正常返回。站内图床（七牛两个域名要靠 Referer 白名单）和站内地址不动。
     */
    private static final Pattern IMG_TAG = Pattern.compile("(?i)<img\\b[^>]*>");
    private static final Pattern TAG_SRC = Pattern.compile("(?i)(?<![\\w-])src\\s*=\\s*[\"']\\s*https?://([^/\"'\\s>:]+)");
    private static final Pattern HAS_REFERRER_POLICY = Pattern.compile("(?i)\\breferrerpolicy\\s*=");

    private QiniuImageUrl() {
    }

    /** 给指向外站的 &lt;img&gt; 加 referrerpolicy="no-referrer"（原因见上面 IMG_TAG 的注释）。只改渲染输出，不动库里的原文。 */
    public static String externalImagesWithoutReferrer(String html) {
        if (html == null || html.isEmpty() || html.indexOf("<img") < 0 && html.indexOf("<IMG") < 0) {
            return html;
        }
        Matcher tags = IMG_TAG.matcher(html);
        StringBuffer out = new StringBuffer(html.length() + 64);
        while (tags.find()) {
            String tag = tags.group();
            Matcher src = TAG_SRC.matcher(tag);
            if (src.find() && !isOwnHost(src.group(1)) && !HAS_REFERRER_POLICY.matcher(tag).find()) {
                tag = tag.substring(0, 4) + " referrerpolicy=\"no-referrer\"" + tag.substring(4);
            }
            tags.appendReplacement(out, Matcher.quoteReplacement(tag));
        }
        tags.appendTail(out);
        return out.toString();
    }

    public static boolean isMediaUrl(String url) {
        if (url == null || url.isEmpty()) {
            return false;
        }
        try {
            return BlogIdentity.isMediaHost(java.net.URI.create(url).getHost());
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static boolean isOwnHost(String host) {
        return BlogIdentity.isMediaHost(host) || BlogIdentity.isSiteHost(host);
    }

    /** 给 HTML 里所有指向图床、且尚未带处理参数的 &lt;img&gt; 补上参数。 */
    public static String rewriteImages(String html) {
        if (html == null || html.isEmpty()) {
            return html;
        }
        Matcher matcher = IMG_SRC.matcher(html);
        StringBuffer out = new StringBuffer(html.length() + 64);
        while (matcher.find()) {
            String url = matcher.group(2);
            if (!isMediaUrl(url)) {
                continue;
            }
            matcher.appendReplacement(out,
                    Matcher.quoteReplacement(matcher.group(1) + withParams(url) + matcher.group(3)));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    /**
     * 评论正文在网页上的版本：和 {@link #rewriteImages} 一样补处理参数，另外给这些图加 srcset / sizes。
     * 只用于网页——邮件那边会把图片换成内嵌附件，不能留着指向图床的 srcset。已带参数的图原样不动。
     */
    public static String rewriteCommentImages(String html) {
        if (html == null || html.isEmpty()) {
            return html;
        }
        Matcher matcher = IMG_SRC.matcher(html);
        StringBuffer out = new StringBuffer(html.length() + 512);
        while (matcher.find()) {
            // 评论正文可能被规范化两遍（列表查询内外各一次）：第二遍重建 <img> 时 srcset 已经丢了、src 却带着这里加的默认参数，
            // 按原图重新生成，结果和只处理一遍一样
            String url = matcher.group(2);
            if (!isMediaUrl(url)) {
                continue;
            }
            String bare = url.endsWith(PARAMS) ? url.substring(0, url.length() - PARAMS.length()) : url;
            String replacement = matcher.group(1) + withParams(bare) + matcher.group(3);
            if (bare.indexOf('?') < 0 && !preserveOriginalFormat(bare)) {
                StringBuilder srcset = new StringBuilder();
                for (int width : COMMENT_WIDTHS) {
                    if (srcset.length() > 0) {
                        srcset.append(", ");
                    }
                    srcset.append(bare).append(params(width)).append(' ').append(width).append('w');
                }
                replacement += " srcset=\"" + srcset + "\" sizes=\"" + COMMENT_SIZES + "\"";
            }
            matcher.appendReplacement(out, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    private static String params(int width) {
        return "?imageMogr2/thumbnail/" + width + "x/quality/78/format/webp/ignore-error/1";
    }

    /**
     * 评论头像的展示地址：站内图床的头像（博主/夫人的 690px 原图等）换成 120 宽缩略图，
     * 界面上只有 23~52px，手机 3 倍屏也够用。
     *
     * <p>只用于渲染。身份标签按库里的原始 avatar 精确比对（{@code CommentOrigin}、
     * CommentsMapper 的 author_role），这里返回的地址不能拿去做判断。</p>
     */
    public static String avatar(String url) {
        if (url == null || url.indexOf('?') >= 0 || !isMediaUrl(url)) {
            return url;
        }
        return url + AVATAR_PARAMS;
    }

    /** 已经带参数（或带任意 query）的原样返回，避免把 imageMogr2 叠成两层。 */
    private static boolean preserveOriginalFormat(String url) {
        String path = url.toLowerCase(java.util.Locale.ROOT);
        return path.endsWith(".gif") || path.endsWith(".svg");
    }

    public static String withParams(String url) {
        if (url == null || url.indexOf('?') >= 0 || preserveOriginalFormat(url)) {
            return url;
        }
        return url + PARAMS;
    }
}
