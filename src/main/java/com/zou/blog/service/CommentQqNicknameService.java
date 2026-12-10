package com.zou.blog.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

@Service
public class CommentQqNicknameService {
    private static final int MAX_RESPONSE_BYTES = 8192;
    private static final HttpUrl PROVIDER = Objects.requireNonNull(
            HttpUrl.parse("https://apis.kit9.cn/api/qq_material/api.php"));

    private final Cache<String, String> nicknames = Caffeine.newBuilder()
            .maximumSize(2048).expireAfterWrite(30, TimeUnit.MINUTES).build();
    private final ObjectMapper mapper;
    private final OkHttpClient http;
    private final HttpUrl provider;

    @Autowired
    public CommentQqNicknameService(ObjectMapper mapper) {
        this(mapper, new OkHttpClient.Builder().callTimeout(3, TimeUnit.SECONDS)
                .followRedirects(false).followSslRedirects(false).build(), PROVIDER);
    }

    CommentQqNicknameService(ObjectMapper mapper, OkHttpClient http, HttpUrl provider) {
        this.mapper = mapper;
        this.http = http;
        this.provider = provider;
    }

    public String findNickname(String qq) {
        if (!isValidQq(qq)) return null;
        return nicknames.get(qq, this::fetchNickname);
    }

    public static boolean isValidQq(String qq) {
        return qq != null && qq.matches("[0-9]{5,11}");
    }

    private String fetchNickname(String qq) {
        Request request = new Request.Builder().url(provider.newBuilder()
                .addQueryParameter("qq", qq).build())
                .header("Accept", "application/json").build();
        try (Response response = http.newCall(request).execute()) {
            if (!response.isSuccessful() || response.body() == null) return null;
            byte[] bytes = response.peekBody(MAX_RESPONSE_BYTES + 1L).bytes();
            if (bytes.length > MAX_RESPONSE_BYTES) return null;
            JsonNode result = mapper.readTree(bytes);
            if (result == null || !"200".equals(result.path("code").asText())) return null;
            JsonNode name = result.path("data").path("name");
            if (!name.isTextual()) return null;
            String nickname = name.asText().trim();
            return nickname.isEmpty() || nickname.length() > 80 || nickname.chars().anyMatch(Character::isISOControl)
                    ? null : nickname;
        } catch (IOException unavailable) {
            return null;
        }
    }
}
