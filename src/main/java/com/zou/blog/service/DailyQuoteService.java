package com.zou.blog.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.time.Clock;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

/** A single bounded upstream response serves both the text and audio endpoints. */
@Service
public class DailyQuoteService {
    static final String API_URL = "https://dict.youdao.com/infoline/style/cardList?mode=publish&client=mobile&style=daily";
    private static final long SUCCESS_TTL_MS = 5 * 60 * 1000;
    private static final long FAILURE_TTL_MS = 30 * 1000;
    private static final Logger log = LoggerFactory.getLogger(DailyQuoteService.class);
    private final RestTemplate restTemplate;
    private final Clock clock;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private LocalDate quoteDay;
    private Map<String, String> dailyQuote;
    private LocalDate responseDay;
    private long responseExpiresAt;
    private Card response;

    @Autowired
    public DailyQuoteService(RestTemplate restTemplate) {
        this(restTemplate, Clock.systemDefaultZone());
    }

    DailyQuoteService(RestTemplate restTemplate, Clock clock) {
        this.restTemplate = restTemplate;
        this.clock = clock;
    }

    public synchronized Map<String, String> getQuote() {
        LocalDate today = LocalDate.now(clock);
        if (today.equals(quoteDay) && dailyQuote != null) {
            return new HashMap<>(dailyQuote);
        }
        Card card = card(today);
        Map<String, String> result = new HashMap<>();
        if (card.en != null && card.cn != null) {
            result.put("en", card.en);
            result.put("cn", card.cn);
            result.put("success", "true");
            quoteDay = today;
            dailyQuote = new HashMap<>(result);
        } else {
            result.put("en", "The best time to plant a tree was 10 years ago. The second best time is now.");
            result.put("cn", "种一棵树最好的时间是十年前，其次是现在。");
            result.put("success", "false");
        }
        return result;
    }

    public synchronized Map<String, Object> getVoice() {
        Card card = card(LocalDate.now(clock));
        Map<String, Object> result = new HashMap<>();
        result.put("voiceUrl", card.voice == null ? "" : card.voice);
        result.put("success", card.voice != null);
        if (card.voice == null) {
            result.put("message", "获取音频URL失败");
        }
        return result;
    }

    private Card card(LocalDate today) {
        if (response != null && today.equals(responseDay) && clock.millis() < responseExpiresAt) {
            return response;
        }
        Card loaded = new Card();
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.add("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36");
            headers.add("Accept", "application/json, text/plain, */*");
            headers.add("Host", "dict.youdao.com");
            ResponseEntity<String> upstream = restTemplate.exchange(API_URL, HttpMethod.GET,
                    new HttpEntity<String>(headers), String.class);
            if (upstream.getStatusCode() != HttpStatus.OK || upstream.getBody() == null) {
                throw new IllegalStateException("empty upstream response");
            }
            JsonNode root = objectMapper.readTree(upstream.getBody());
            if (root == null || !root.isArray() || root.size() == 0) {
                throw new IllegalStateException("unexpected upstream response");
            }
            JsonNode first = root.get(0);
            if (first.hasNonNull("title") && first.hasNonNull("summary")) {
                loaded.en = first.get("title").asText().trim();
                loaded.cn = first.get("summary").asText().trim();
            }
            for (JsonNode item : root) {
                if (item.hasNonNull("voice") && !item.get("voice").asText().trim().isEmpty()) {
                    loaded.voice = item.get("voice").asText().trim();
                    break;
                }
            }
        } catch (Exception exception) {
            log.warn("获取每日一句失败，短期使用备用数据: {}", exception.getClass().getSimpleName());
        }
        response = loaded;
        responseDay = today;
        responseExpiresAt = clock.millis() + (loaded.en != null && loaded.cn != null && loaded.voice != null
                ? SUCCESS_TTL_MS : FAILURE_TTL_MS);
        return loaded;
    }

    private static class Card {
        String en;
        String cn;
        String voice;
    }
}
