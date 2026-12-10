package com.total.ai;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/** Only the public summary_text parts are eligible for delivery. Multiple snapshots can confirm the same part. */
final class OfficialPublicSummary {
    private final Consumer<String> output;
    private final Map<Long, StringBuilder> delivered = new HashMap<>();

    OfficialPublicSummary(Consumer<String> output) {
        this.output = output;
    }

    static String fromResponse(JsonNode response) {
        StringBuilder text = new StringBuilder();
        OfficialPublicSummary collector = new OfficialPublicSummary(text::append);
        collector.finish(response);
        return text.toString();
    }

    private void finish(JsonNode response) {
        int index = 0;
        for (JsonNode item : response.path("output")) acceptItem(index++, item);
    }

    void accept(JsonNode event) {
        if (output == null) return;
        int item = event.path("output_index").asInt(0);
        int part = event.path("summary_index").asInt(0);
        String type = event.path("type").asText();
        switch (type) {
            case "response.reasoning_summary_text.delta":
                deliver(item, part, event.path("delta").textValue(), false);
                break;
            case "response.reasoning_summary_text.done":
                deliver(item, part, event.path("text").textValue(), true);
                break;
            case "response.reasoning_summary_part.done":
                acceptPart(item, part, event.path("part"));
                break;
            case "response.output_item.done":
                acceptItem(item, event.path("item"));
                break;
            case "response.completed":
                finish(event.path("response"));
                break;
            default:
                break;
        }
    }

    private void acceptItem(int index, JsonNode item) {
        if (!"reasoning".equals(item.path("type").textValue())) return;
        int part = 0;
        for (JsonNode value : item.path("summary")) acceptPart(index, part++, value);
    }

    private void acceptPart(int item, int part, JsonNode value) {
        if ("summary_text".equals(value.path("type").textValue())) deliver(item, part, value.path("text").textValue(), true);
    }

    private void deliver(int item, int part, String text, boolean snapshot) {
        if (text == null || text.isEmpty()) return;
        long key = ((long) item << 32) | (part & 0xffffffffL);
        StringBuilder sent = delivered.get(key);
        if (sent == null) {
            if (!delivered.isEmpty()) output.accept("\n\n");
            sent = new StringBuilder();
            delivered.put(key, sent);
        }
        if (snapshot) {
            if (!text.startsWith(sent.toString()) || text.length() == sent.length()) return;
            text = text.substring(sent.length());
        }
        sent.append(text);
        output.accept(text);
    }
}
