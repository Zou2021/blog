package com.zou.blog.service;

import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.Base64;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

/** Relays only a fixed QQ avatar, without retaining a server-side copy. */
@Service
public class CommentQqAvatarService {
    private static final int MAX_BYTES = 128 * 1024;
    private static final HttpUrl UPSTREAM = Objects.requireNonNull(HttpUrl.parse("https://q1.qlogo.cn/g"));

    private final OkHttpClient http;
    private final HttpUrl upstream;

    @Autowired
    public CommentQqAvatarService() {
        this(new OkHttpClient.Builder().callTimeout(3, TimeUnit.SECONDS)
                .followRedirects(false).followSslRedirects(false).build(), UPSTREAM);
    }

    CommentQqAvatarService(OkHttpClient http, HttpUrl upstream) {
        this.http = http;
        this.upstream = upstream;
    }

    public String findAvatar(String qq) {
        if (!CommentQqNicknameService.isValidQq(qq)) return null;
        HttpUrl url = upstream.newBuilder().addQueryParameter("b", "qq")
                .addQueryParameter("nk", qq).addQueryParameter("s", "100").build();
        Request request = new Request.Builder().url(url)
                .header("Accept", "image/jpeg,image/png,image/gif,image/webp").build();
        try (Response response = http.newCall(request).execute()) {
            ResponseBody body = response.body();
            if (!response.isSuccessful() || body == null || body.contentLength() > MAX_BYTES) return null;
            byte[] bytes = response.peekBody(MAX_BYTES + 1L).bytes();
            if (bytes.length > MAX_BYTES) return null;
            String format = imageFormat(bytes);
            return format == null ? null : "data:image/" + format + ";base64," + Base64.getEncoder().encodeToString(bytes);
        } catch (IOException unavailable) {
            return null;
        }
    }

    private static String imageFormat(byte[] bytes) {
        if (bytes.length < 12) return null;
        if ((bytes[0] & 255) == 255 && (bytes[1] & 255) == 216 && (bytes[2] & 255) == 255) return "jpeg";
        if ((bytes[0] & 255) == 137 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G') return "png";
        String header = new String(bytes, 0, 12, java.nio.charset.StandardCharsets.US_ASCII);
        if (header.startsWith("GIF87a") || header.startsWith("GIF89a")) return "gif";
        if (header.startsWith("RIFF") && header.endsWith("WEBP")) return "webp";
        return null;
    }
}
