package com.zou.blog.service.miniapp;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/**
 * 小程序后端返回的 ISO 时间字符串（如 2026-10-05T08:12:00.000+08:00）转成后台表格里的短格式。
 */
public final class MiniappTimes {

    private static final ZoneId BEIJING = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter DISPLAY = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final DateTimeFormatter DISPLAY_SECONDS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private MiniappTimes() {
    }

    /** 解析失败时原样返回，不让一条脏数据把整页渲染打断。 */
    public static String display(String iso) {
        return display(iso, DISPLAY);
    }

    public static String displaySeconds(String iso) {
        return display(iso, DISPLAY_SECONDS);
    }

    private static String display(String iso, DateTimeFormatter precision) {
        if (iso == null || iso.trim().isEmpty()) {
            return "";
        }
        try {
            return OffsetDateTime.parse(iso.trim()).atZoneSameInstant(BEIJING).format(precision);
        } catch (DateTimeParseException e) {
            return iso;
        }
    }
}
