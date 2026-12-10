package com.zou.blog.web.resource;

import org.springframework.core.io.Resource;
import org.springframework.web.servlet.resource.AbstractResourceResolver;
import org.springframework.web.servlet.resource.ResourceResolverChain;
import org.springframework.web.util.UriUtils;

import javax.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Rejects Windows special paths before PathResourceResolver touches the filesystem.
 * Application mitigation for CVE-2026-22745 while this application uses Spring 5.3.
 */
public final class UploadPathGuardResolver extends AbstractResourceResolver {
    private static final int MAX_PATH_LENGTH = 4096;
    private static final Pattern DEVICE = Pattern.compile(
            "(?i)(?:CON|PRN|AUX|NUL|CLOCK\\$|CONIN\\$|CONOUT\\$|COM[1-9¹²³]|LPT[1-9¹²³])");

    @Override
    protected Resource resolveResourceInternal(HttpServletRequest request, String requestPath,
            List<? extends Resource> locations, ResourceResolverChain chain) {
        // Spring normalizes backslashes and duplicate slashes before invoking resolvers.
        // Inspect the original URI too, so a UNC/device prefix cannot disappear first.
        if (!isSafePath(requestPath)
                || (request != null && !isSafePath(request.getRequestURI()))) {
            return null;
        }
        return chain.resolveResource(request, requestPath, locations);
    }

    @Override
    protected String resolveUrlPathInternal(String path, List<? extends Resource> locations,
            ResourceResolverChain chain) {
        return isSafePath(path) ? chain.resolveUrlPath(path, locations) : null;
    }

    static boolean isSafePath(String path) {
        if (path == null || path.isEmpty() || path.length() > MAX_PATH_LENGTH) {
            return false;
        }
        final String decoded;
        try {
            decoded = UriUtils.decode(path, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException invalidEncoding) {
            return false;
        }
        // No repeated decoding, network paths, drive/stream syntax, matrix parameters,
        // wildcard names, or Windows path punctuation. This check performs no file I/O.
        if (decoded.contains("//")) {
            return false;
        }
        for (int i = 0; i < decoded.length(); i++) {
            char c = decoded.charAt(i);
            if (Character.isISOControl(c) || "\\:%?*\"<>|;".indexOf(c) >= 0) {
                return false;
            }
        }
        String relative = decoded.startsWith("/") ? decoded.substring(1) : decoded;
        for (String segment : relative.split("/", -1)) {
            if (segment.isEmpty() || segment.equals(".") || segment.equals("..")
                    || segment.endsWith(".") || segment.endsWith(" ")) {
                return false;
            }
            int dot = segment.indexOf('.');
            String stem = (dot >= 0 ? segment.substring(0, dot) : segment).trim();
            if (DEVICE.matcher(stem).matches()) {
                return false;
            }
        }
        return true;
    }
}
