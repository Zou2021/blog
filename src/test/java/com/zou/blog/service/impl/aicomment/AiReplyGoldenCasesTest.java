package com.zou.blog.service.impl.aicomment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import java.io.InputStream;
import java.util.*;
import java.util.stream.Stream;
import static org.junit.jupiter.api.Assertions.*;

/** A fixed review set covers real reported phrases plus synthetic boundary examples, not live sends. */
class AiReplyGoldenCasesTest {
    static Stream<JsonNode> examples() throws Exception {
        try(InputStream in=AiReplyGoldenCasesTest.class.getResourceAsStream("/ai-reply-experience-cases.json")) {
            List<JsonNode> result=new ArrayList<>();new ObjectMapper().readTree(in).forEach(result::add);return result.stream();
        }
    }
    @ParameterizedTest @MethodSource("examples")
    void keepsUsefulRepliesAndRejectsPaddingEchoesUnsafeCodeAndInventedClaims(JsonNode example) {
        ObjectMapper mapper=new ObjectMapper();String text=example.path("reply").asText();
        com.fasterxml.jackson.databind.node.ObjectNode output=mapper.createObjectNode().put("reply",text);
        output.putArray("emojis");AiReplyDraft.Category category=AiReplyDraft.Category.valueOf(example.path("category").asText());
        AiReplyDraft.Payload payload=AiReplyDraft.parse(output.toString(),mapper);
        boolean accepted=AiReplyDraft.validate(payload,Collections.emptySet(),Collections.emptySet(),category).isValid()
                && AiReplyDraft.evaluateQuality(AiReplyDraft.compose(payload),example.path("comment").asText(),category)>=.6;
        assertEquals(example.path("accepted").asBoolean(),accepted,example.toString());
    }
}
