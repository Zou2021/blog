package com.zou.blog.service.impl;

import com.zou.blog.mapper.generator.ArticleTagMapper;
import com.zou.blog.mapper.generator.TagMapper;
import com.zou.blog.model.domain.ArticleTagExample;
import com.zou.blog.model.domain.Tag;
import com.zou.blog.model.domain.TagExample;
import com.zou.blog.service.TagService;
import com.zou.blog.service.TagValidationException;
import com.zou.blog.service.support.CommentCacheInvalidator;
import com.zou.blog.service.support.TagCacheInvalidator;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.annotation.Resource;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

@Service
@Transactional(rollbackFor = Exception.class)
public class TagServiceImpl implements TagService {
    private static final String TAGS_CACHE_KEY = "'tag'";
    private static final String TAGS_CACHE_NAME = "tags";
    /**
     * 文章列表缓存里存着 GROUP_CONCAT 出来的 tagsName，标签改名或删除后必须一并失效，
     * 否则前台文章卡片上最多还会挂着旧标签直到 30 分钟 TTL 到期。
     */
    private static final String ARTICLES_CACHE_NAME = CommentCacheInvalidator.ARTICLES_CACHE_NAME;
    private static final String NEW_TAG_PREFIX = "new:";
    private static final int MAX_TAG_LENGTH = 255;
    private static final Pattern WHITESPACE_PATTERN = Pattern.compile("[\\s\\p{Z}]+");
    private static final Pattern URL_SEPARATOR_PATTERN = Pattern.compile("[/\\\\?#%]+");
    private static final Pattern DASH_PATTERN = Pattern.compile("-+");

    @Resource
    private TagCacheInvalidator tagCacheInvalidator;

    @Resource
    private TagMapper tagMapper;

    @Resource
    private ArticleTagMapper articleTagMapper;

    @Override
    @Cacheable(value = TAGS_CACHE_NAME, key = TAGS_CACHE_KEY)
    public List<Tag> findTags() {
        return tagMapper.selectByExample(null);
    }

    @Override
    public Tag findByTagId(int linkId) {
        return tagMapper.selectByPrimaryKey(linkId);
    }

    @Override
    public Tag save(Tag tag) {
        normalizeAndValidate(tag, false);
        assertUnique(tag, null);
        // 创建标签只能使用数据库 AUTO_INCREMENT。显式清空客户端或 ORM 可能带入的
        // 主键，避免 Integer 被雪花 ID 截断后以无符号 generated key 读回。
        tag.setTagId(null);
        try {
            tagMapper.insert(tag);
        } catch (RuntimeException exception) {
            if (!isDuplicateKey(exception)) {
                throw exception;
            }
            throw duplicateConstraintException(tag, null, exception);
        }
        if (tag.getTagId() == null) {
            throw new IllegalStateException("标签保存成功后未返回标签ID");
        }
        tagCacheInvalidator.invalidateAfterCommit(false);
        return tag;
    }

    @Override
    public Tag update(Tag tag) {
        normalizeAndValidate(tag, true);
        assertUnique(tag, tag.getTagId());
        try {
            int updated = tagMapper.updateByPrimaryKeySelective(tag);
            if (updated == 0) {
                throw new TagValidationException("标签不存在或已被删除");
            }
        } catch (RuntimeException exception) {
            if (!isDuplicateKey(exception)) {
                throw exception;
            }
            throw duplicateConstraintException(tag, tag.getTagId(), exception);
        }
        tagCacheInvalidator.invalidateAfterCommit(true);
        return tag;
    }

    @Override
    public void remove(int tagId) {
        tagMapper.deleteByPrimaryKey(tagId);
        // mayday_article_tag 上没有外键，只删主表会把关联行留成孤儿，且随每次删标签累积。
        // 类级已有 @Transactional，两条删除在同一事务内。
        ArticleTagExample relationExample = new ArticleTagExample();
        relationExample.createCriteria().andTagIdEqualTo((long) tagId);
        articleTagMapper.deleteByExample(relationExample);
        tagCacheInvalidator.invalidateAfterCommit(true);
    }

    @Override
    public Tag findByTagUrl(String tagUrl) {
        if (tagUrl == null) {
            return null;
        }
        try {
            // URL 路径中的 + 是字面量，不应按 application/x-www-form-urlencoded 规则转为空格。
            tagUrl = URLDecoder.decode(tagUrl.replace("+", "%2B"), StandardCharsets.UTF_8.name());
        } catch (Exception ignored) {
            // 解码失败时继续使用原始路径，兼容历史数据。
        }
        String decodedUrl = Normalizer.normalize(tagUrl, Normalizer.Form.NFKC).trim();
        if (decodedUrl.isEmpty()) {
            return null;
        }

        TagExample tagExample = new TagExample();
        tagExample.createCriteria().andTagUrlEqualTo(decodedUrl);
        List<Tag> exactMatches = tagMapper.selectByExample(tagExample);
        if (exactMatches != null && !exactMatches.isEmpty()) {
            return exactMatches.get(0);
        }
        String normalizedUrl = normalizeUrl(decodedUrl);
        if (!normalizedUrl.equals(decodedUrl)) {
            TagExample normalizedExample = new TagExample();
            normalizedExample.createCriteria().andTagUrlEqualTo(normalizedUrl);
            List<Tag> normalizedMatches = tagMapper.selectByExample(normalizedExample);
            if (normalizedMatches != null && !normalizedMatches.isEmpty()) {
                return normalizedMatches.get(0);
            }
        }
        return findByNormalizedUrl(normalizedUrl, null, allTags());
    }

    @Override
    public Long[] resolveTagIds(String[] tagTokens) {
        if (tagTokens == null) {
            return null;
        }

        Set<Long> resolvedIds = new LinkedHashSet<>();
        for (String rawToken : tagTokens) {
            String token = rawToken == null ? "" : rawToken.trim();
            if (token.isEmpty()) {
                continue;
            }

            Tag tag;
            if (token.startsWith(NEW_TAG_PREFIX)) {
                tag = findOrCreateByName(token.substring(NEW_TAG_PREFIX.length()));
            } else if (isInteger(token)) {
                tag = findExistingByToken(token);
            } else {
                // 兼容旧客户端直接提交新标签名称的情况。
                tag = findOrCreateByName(token);
            }
            resolvedIds.add(tag.getTagId().longValue());
        }
        return resolvedIds.toArray(new Long[0]);
    }

    private Tag findExistingByToken(String token) {
        final int tagId;
        try {
            tagId = Integer.parseInt(token);
        } catch (NumberFormatException exception) {
            throw new TagValidationException("标签选择无效，请刷新页面后重试", exception);
        }
        Tag tag = tagMapper.selectByPrimaryKey(tagId);
        if (tag == null) {
            throw new TagValidationException("标签不存在或已删除，请刷新页面后重试");
        }
        return tag;
    }

    private Tag findOrCreateByName(String rawName) {
        String normalizedName = normalizeName(rawName);
        validateName(normalizedName);

        List<Tag> currentTags = allTags();
        Tag existing = findByNormalizedName(normalizedName, null, currentTags);
        if (existing != null) {
            return existing;
        }

        String baseUrl = generatedUrl(normalizedName);
        for (int attempt = 0; attempt < 10; attempt++) {
            Tag candidate = new Tag();
            candidate.setTagName(normalizedName);
            candidate.setTagUrl(generatedUrlCandidate(baseUrl, normalizedName, attempt));
            try {
                return save(candidate);
            } catch (TagValidationException exception) {
                // 另一请求可能刚刚创建了同名标签；重新读取并复用其主键。
                Tag concurrentMatch = findByNormalizedName(normalizedName, null, allTags());
                if (concurrentMatch != null) {
                    return concurrentMatch;
                }
                // 仅路径发生冲突时使用稳定后缀重试，绝不重复插入同名标签。
                if (findByNormalizedUrl(candidate.getTagUrl(), null, allTags()) == null) {
                    throw exception;
                }
            }
        }
        throw new TagValidationException("无法为新标签生成唯一路径，请前往标签管理手动创建");
    }

    private void normalizeAndValidate(Tag tag, boolean requireId) {
        if (tag == null) {
            throw new TagValidationException("标签不能为空");
        }
        if (requireId && tag.getTagId() == null) {
            throw new TagValidationException("缺少要修改的标签ID");
        }

        String normalizedName = normalizeName(tag.getTagName());
        String normalizedUrl = normalizeUrl(tag.getTagUrl());
        validateName(normalizedName);
        validateUrl(normalizedUrl);
        tag.setTagName(normalizedName);
        tag.setTagUrl(normalizedUrl);
    }

    private void validateName(String tagName) {
        if (tagName.isEmpty()) {
            throw new TagValidationException("标签名称不能为空");
        }
        if (tagName.length() > MAX_TAG_LENGTH) {
            throw new TagValidationException("标签名称不能超过255个字符");
        }
    }

    private void validateUrl(String tagUrl) {
        if (tagUrl.isEmpty()) {
            throw new TagValidationException("标签路径不能为空");
        }
        if (tagUrl.length() > MAX_TAG_LENGTH) {
            throw new TagValidationException("标签路径不能超过255个字符");
        }
        if (URL_SEPARATOR_PATTERN.matcher(tagUrl).find()) {
            throw new TagValidationException("标签路径不能包含 /、\\、?、# 或 %");
        }
        if (".".equals(tagUrl) || "..".equals(tagUrl)) {
            throw new TagValidationException("标签路径不能为 . 或 ..");
        }
    }

    private void assertUnique(Tag candidate, Integer excludedTagId) {
        List<Tag> tags = allTags();
        Tag nameConflict = findByNormalizedName(candidate.getTagName(), excludedTagId, tags);
        if (nameConflict != null) {
            throw new TagValidationException("标签名称“" + candidate.getTagName() + "”已存在");
        }
        Tag urlConflict = findByNormalizedUrl(candidate.getTagUrl(), excludedTagId, tags);
        if (urlConflict != null) {
            throw new TagValidationException("标签路径“" + candidate.getTagUrl() + "”已存在");
        }
    }

    private TagValidationException duplicateConstraintException(
            Tag candidate,
            Integer excludedTagId,
            RuntimeException cause) {
        try {
            List<Tag> tags = allTags();
            if (findByNormalizedName(candidate.getTagName(), excludedTagId, tags) != null) {
                return new TagValidationException(
                        "标签名称“" + candidate.getTagName() + "”已存在", cause);
            }
            if (findByNormalizedUrl(candidate.getTagUrl(), excludedTagId, tags) != null) {
                return new TagValidationException(
                        "标签路径“" + candidate.getTagUrl() + "”已存在", cause);
            }
        } catch (RuntimeException lookupFailure) {
            cause.addSuppressed(lookupFailure);
        }
        return new TagValidationException("标签名称或路径已存在，请勿重复添加", cause);
    }

    private Tag findByNormalizedName(String name, Integer excludedTagId, List<Tag> tags) {
        String expected = canonicalKey(normalizeName(name));
        for (Tag tag : tags) {
            if (!sameRecord(tag, excludedTagId)
                    && expected.equals(canonicalKey(normalizeName(tag.getTagName())))) {
                return tag;
            }
        }
        return null;
    }

    private Tag findByNormalizedUrl(String url, Integer excludedTagId, List<Tag> tags) {
        String expected = canonicalKey(normalizeUrl(url));
        for (Tag tag : tags) {
            if (!sameRecord(tag, excludedTagId)
                    && expected.equals(canonicalKey(normalizeUrl(tag.getTagUrl())))) {
                return tag;
            }
        }
        return null;
    }

    private boolean sameRecord(Tag tag, Integer excludedTagId) {
        return excludedTagId != null && excludedTagId.equals(tag.getTagId());
    }

    private List<Tag> allTags() {
        List<Tag> tags = tagMapper.selectByExample(null);
        return tags == null ? new ArrayList<>() : tags;
    }

    private String generatedUrl(String normalizedName) {
        String url = normalizeUrl(normalizedName);
        url = URL_SEPARATOR_PATTERN.matcher(url).replaceAll("-");
        url = DASH_PATTERN.matcher(url).replaceAll("-");
        url = trimDashes(url);
        if (url.isEmpty() || ".".equals(url) || "..".equals(url)) {
            url = "tag-" + Integer.toHexString(canonicalKey(normalizedName).hashCode());
        }
        return truncate(url, MAX_TAG_LENGTH);
    }

    private String generatedUrlCandidate(String baseUrl, String normalizedName, int attempt) {
        if (attempt == 0) {
            return baseUrl;
        }
        String suffix = "-" + Integer.toHexString(canonicalKey(normalizedName).hashCode());
        if (attempt > 1) {
            suffix += "-" + attempt;
        }
        return truncate(baseUrl, MAX_TAG_LENGTH - suffix.length()) + suffix;
    }

    private String normalizeName(String value) {
        if (value == null) {
            return "";
        }
        String normalized = Normalizer.normalize(value, Normalizer.Form.NFKC).trim();
        return WHITESPACE_PATTERN.matcher(normalized).replaceAll(" ");
    }

    private String normalizeUrl(String value) {
        if (value == null) {
            return "";
        }
        String normalized = Normalizer.normalize(value, Normalizer.Form.NFKC).trim();
        normalized = WHITESPACE_PATTERN.matcher(normalized).replaceAll("-");
        return DASH_PATTERN.matcher(normalized).replaceAll("-");
    }

    private String canonicalKey(String value) {
        return value.toLowerCase(Locale.ROOT);
    }

    private boolean isInteger(String value) {
        if (value.isEmpty()) {
            return false;
        }
        int start = value.charAt(0) == '-' ? 1 : 0;
        if (start == value.length()) {
            return false;
        }
        for (int index = start; index < value.length(); index++) {
            if (!Character.isDigit(value.charAt(index))) {
                return false;
            }
        }
        return true;
    }

    private boolean isDuplicateKey(Throwable exception) {
        Throwable current = exception;
        while (current != null) {
            if (current instanceof DuplicateKeyException) {
                return true;
            }
            if (current instanceof SQLException) {
                String sqlState = ((SQLException) current).getSQLState();
                if (sqlState != null && sqlState.startsWith("23")) {
                    return true;
                }
            }
            current = current.getCause();
        }
        return false;
    }

    private String trimDashes(String value) {
        int start = 0;
        int end = value.length();
        while (start < end && value.charAt(start) == '-') {
            start++;
        }
        while (end > start && value.charAt(end - 1) == '-') {
            end--;
        }
        return value.substring(start, end);
    }

    private String truncate(String value, int maxLength) {
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
