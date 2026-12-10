package com.zou.blog.service.image;

import com.zou.blog.config.QiniuCoverProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 统计 img/ 下每个文件被哪里引用：文章正文（含草稿、回收站）、评论正文与头像、站点模板和脚本。
 *
 * <p>站点文件这一项必须有：恋爱页相册、博主 / 博主夫人的评论头像（身份标记按这个地址精确匹配）、
 * 404 和打赏二维码都是写死在模板里的，库里查不到，误删会直接裂图。</p>
 */
@Slf4j
@Component
public class ImageReferenceFinder {

    private static final String[] SITE_PATTERNS = {
            "classpath*:templates/**/*.html",
            "classpath*:static/**/*.js",
            "classpath*:static/**/*.css"
    };

    private final ImageUsageIndex usage;
    private final QiniuCoverProperties properties;
    /** 站点文件打进 jar 后不会变，扫一次即可 */
    private volatile Map<String, List<String>> siteReferences;

    public ImageReferenceFinder(ImageUsageIndex usage,QiniuCoverProperties properties) {
        this.usage=usage;
        this.properties=properties;
    }

    public java.util.Set<String> usedKeys() {
        java.util.Set<String> result=usage.usedKeys();
        result.addAll(siteKeys());
        return result;
    }

    public java.util.Set<String> siteKeys() {
        QiniuCoverProperties.Image config=properties.getImage();
        return siteReferences(config.getDomain(),config.getPrefix()).keySet();
    }

    public Map<String, ImageReferences> indexed(java.util.Collection<String> keys) {
        if (keys.isEmpty()) return java.util.Collections.emptyMap();
        Map<String,ImageReferences> found=usage.readKeys(keys);
        QiniuCoverProperties.Image config=properties.getImage();
        Map<String,List<String>> site=siteReferences(config.getDomain(),config.getPrefix());
        for(String key:keys) {
            for(String path:site.getOrDefault(key,java.util.Collections.emptyList())) refs(found,key).addSiteFile(path);
        }
        return found;
    }

    private static ImageReferences refs(Map<String, ImageReferences> result, String key) {
        return result.computeIfAbsent(key, ignored -> new ImageReferences());
    }

    private Map<String, List<String>> siteReferences(String domain, String prefix) {
        Map<String, List<String>> cached = siteReferences;
        if (cached != null) {
            return cached;
        }
        Map<String, List<String>> found = new LinkedHashMap<>();
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver(getClass().getClassLoader());
        for (String pattern : SITE_PATTERNS) {
            Resource[] resources;
            try {
                resources = resolver.getResources(pattern);
            } catch (IOException e) {
                log.warn("扫描站点文件失败: {}", pattern, e);
                continue;
            }
            for (Resource resource : resources) {
                String text = read(resource);
                if (text == null || !text.contains(ImageUrlKeys.host(domain))) {
                    continue;
                }
                String path = sitePath(resource);
                for (String key : ImageUrlKeys.extract(text, domain, prefix)) {
                    List<String> files = found.computeIfAbsent(key, ignored -> new ArrayList<>());
                    if (!files.contains(path)) {
                        files.add(path);
                    }
                }
            }
        }
        siteReferences = Collections.unmodifiableMap(found);
        return siteReferences;
    }

    private static String read(Resource resource) {
        try (InputStream in = resource.getInputStream()) {
            return StreamUtils.copyToString(in, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return null;
        }
    }

    /** jar 里的完整 URL 截成 templates/... 或 static/... */
    private static String sitePath(Resource resource) {
        String url;
        try {
            url = resource.getURL().toString();
        } catch (IOException e) {
            return String.valueOf(resource.getFilename());
        }
        for (String root : new String[]{"templates/", "static/"}) {
            int index = url.lastIndexOf("/" + root);
            if (index >= 0) {
                return url.substring(index + 1);
            }
        }
        return String.valueOf(resource.getFilename());
    }
}
