package com.zou.blog.service.image;

import com.zou.blog.config.QiniuCoverProperties;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 后台「附件管理」：七牛 img/ 目录的浏览、上传、删除。
 *
 * <p>和文章编辑器的粘贴上传共用 {@link ArticleImageService}，传上去的都是 img/uuid.扩展名。
 * 列表里带上 {@link ImageReferenceFinder} 查出的引用，删除确认框据此提示；删除本身要邮箱验证码
 * （{@link ImageDeleteVerifier}）。</p>
 */
@Service
public class ImageLibraryService {

    /** 结尾的 ignore-error/1 与 QiniuImageUrl 一致：原图过大时退回原图，而不是 400 裂图。 */
    static final String THUMBNAIL_OPERATION = "imageMogr2/thumbnail/360x/quality/70/format/webp/ignore-error/1";
    private static final Pattern CONTROL = Pattern.compile("[\\x00-\\x1F\\x7F]");
    private static final int MAX_KEY_LENGTH = 750;

    private final ImageObjectStore store;
    private final ImageReferenceFinder referenceFinder;
    private final QiniuCoverProperties properties;

    public ImageLibraryService(ImageObjectStore store, ImageReferenceFinder referenceFinder,
                               QiniuCoverProperties properties) {
        this.store = store;
        this.referenceFinder = referenceFinder;
        this.properties = properties;
    }

    public static final class LibraryPage {
        public int page=1, pages=1, total, unused;
        public long bytes;
        public final List<LibraryImage> images=new ArrayList<>();
    }

    public LibraryPage page(String search,String state,int requested) {
        QiniuCoverProperties.Image config=properties.getImage();
        List<ImageObjectStore.StoredImage> objects=store.list(config.getBucket(),config.getPrefix());
        java.util.Set<String> used=referenceFinder.usedKeys(), site=referenceFinder.siteKeys();
        String term=search==null?"":search.trim().toLowerCase(Locale.ROOT);
        List<ImageObjectStore.StoredImage> matches=new ArrayList<>();
        LibraryPage result=new LibraryPage();
        for(ImageObjectStore.StoredImage item:objects) {
            String key=item.getKey();
            if(key.endsWith("/") || !key.toLowerCase(Locale.ROOT).contains(term)) continue;
            boolean referenced=used.contains(key);
            if(("unused".equals(state)&&referenced) || ("used".equals(state)&&!referenced) || ("site".equals(state)&&!site.contains(key))) continue;
            matches.add(item);
            result.bytes+=item.getSize();
            if(!referenced) result.unused++;
        }
        result.total=matches.size();
        result.pages=Math.max(1,(result.total+59)/60);
        result.page=Math.min(result.pages,Math.max(1,requested));
        List<ImageObjectStore.StoredImage> slice=matches.subList((result.page-1)*60,Math.min(result.page*60,result.total));
        java.util.Set<String> keys=new java.util.LinkedHashSet<>();
        for(ImageObjectStore.StoredImage item:slice) keys.add(item.getKey());
        Map<String,ImageReferences> detail=referenceFinder.indexed(keys);
        for(ImageObjectStore.StoredImage item:slice) result.images.add(new LibraryImage(item,config,detail.getOrDefault(item.getKey(),ImageReferences.NONE)));
        return result;
    }

    public String referenceVersion(String key) {
        ImageReferences refs=referenceFinder.indexed(java.util.Collections.singleton(key)).getOrDefault(key,ImageReferences.NONE);
        return version(refs);
    }
    private String version(ImageReferences refs) {
        StringBuilder text=new StringBuilder();
        for(ImageReferences.ArticleRef article:refs.getArticles()) text.append("a").append(article.getId()).append("|");
        text.append(refs.getCommentIds()).append(refs.getCommentAvatars()).append(refs.getSiteFiles());
        return org.springframework.util.DigestUtils.md5DigestAsHex(text.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    public String referenceVersion(LibraryImage image) {
        return version(image.getReferences());
    }

    /**
     * 删除一个对象。调用方（控制器）负责先核对邮箱验证码；引用情况只在页面上提示，不拦截——
     * 用户明确要求被引用的图也可以删。
     */
    public void delete(String key) {
        String prefix = properties.getImage().getPrefix();
        if (key == null || !key.startsWith(prefix) || key.length() <= prefix.length()
                || key.length() > MAX_KEY_LENGTH || key.contains("..") || key.endsWith("/")
                || CONTROL.matcher(key).find()) {
            throw new ImageUploadException("只能删除 " + prefix + " 目录下的文件");
        }
        store.delete(properties.getImage().getBucket(), key);
    }

    public static final class LibraryImage {
        private final String key;
        private final String name;
        private final String folder;
        private final String url;
        private final String thumbnailUrl;
        private final long size;
        private final long putTime;
        private final boolean image;
        private final ImageReferences references;

        LibraryImage(ImageObjectStore.StoredImage item, QiniuCoverProperties.Image config, ImageReferences references) {
            this.key = item.getKey();
            String relative = key.substring(Math.min(config.getPrefix().length(), key.length()));
            int slash = relative.lastIndexOf('/');
            this.name = slash < 0 ? relative : relative.substring(slash + 1);
            this.folder = slash < 0 ? "" : relative.substring(0, slash + 1);
            this.url = ImageUrlKeys.toUrl(config.getDomain(), key);
            String mime = item.getMimeType() == null ? "" : item.getMimeType().toLowerCase(Locale.ROOT);
            this.image = mime.startsWith("image/");
            // SVG 不走 imageMogr2，直接显示原图
            this.thumbnailUrl = image && !mime.contains("svg") ? url + "?" + THUMBNAIL_OPERATION : url;
            this.size = item.getSize();
            this.putTime = item.getPutTime();
            this.references = references;
        }

        public String getKey() {
            return key;
        }

        public String getName() {
            return name;
        }

        /** img/ 之下的子目录，如 zxf-hq/；根目录为空串 */
        public String getFolder() {
            return folder;
        }

        public String getUrl() {
            return url;
        }

        public String getThumbnailUrl() {
            return thumbnailUrl;
        }

        public long getSize() {
            return size;
        }

        public String getSizeText() {
            if (size < 1024) {
                return size + " B";
            }
            if (size < 1024 * 1024) {
                return String.format(Locale.ROOT, "%.0f KB", size / 1024.0);
            }
            return String.format(Locale.ROOT, "%.1f MB", size / 1024.0 / 1024.0);
        }

        public long getPutTime() {
            return putTime;
        }

        public Date getUploadedAt() {
            return new Date(putTime);
        }

        public boolean isImage() {
            return image;
        }

        public ImageReferences getReferences() {
            return references;
        }
    }
}
