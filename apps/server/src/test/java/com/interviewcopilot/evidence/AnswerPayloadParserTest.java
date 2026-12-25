package com.interviewcopilot.evidence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

/** UT-EVID-006：结构化回答解析（TASK-078）。 */
class AnswerPayloadParserTest {

    private final AnswerPayloadParser parser = new AnswerPayloadParser(new ObjectMapper());

    @Test
    void parsesFencedJsonWithClaimsAndLists() {
        String raw = """
                ```json
                {"answerMarkdown":"我负责 Redis 缓存。","usedFactIds":[11],"claims":[
                  {"text":"我负责 Redis 缓存","factId":11,"kind":"PROJECT"},
                  {"text":"Redis 是内存数据库","factId":null,"kind":"GENERAL"}],
                 "gaps":["缺量化指标"],"followUps":["追问"]}
                ```
                """;

        AnswerPayload payload = parser.parse(raw);

        assertThat(payload.answerMarkdown()).isEqualTo("我负责 Redis 缓存。");
        assertThat(payload.usedFactIds()).containsExactly(11L);
        assertThat(payload.claims()).hasSize(2);
        assertThat(payload.claims().get(0).kind()).isEqualTo(ClaimKind.PROJECT);
        assertThat(payload.claims().get(0).factId()).isEqualTo(11L);
        assertThat(payload.claims().get(1).kind()).isEqualTo(ClaimKind.GENERAL);
        assertThat(payload.claims().get(1).factId()).isNull();
        assertThat(payload.gaps()).containsExactly("缺量化指标");
        assertThat(payload.followUps()).containsExactly("追问");
    }

    @Test
    void rejectsIllegalKindAndMissingText() {
        assertThatThrownBy(() -> parser.parse(
                "{\"claims\":[{\"text\":\"x\",\"kind\":\"MAYBE\"}]}"))
                .isInstanceOf(AnswerPayloadParser.InvalidAnswerPayloadException.class)
                .hasMessageContaining("kind");
        assertThatThrownBy(() -> parser.parse(
                "{\"claims\":[{\"factId\":1,\"kind\":\"PROJECT\"}]}"))
                .isInstanceOf(AnswerPayloadParser.InvalidAnswerPayloadException.class)
                .hasMessageContaining("text");
    }

    @Test
    void rejectsNonJsonAndNonObject() {
        assertThatThrownBy(() -> parser.parse("这不是 JSON"))
                .isInstanceOf(AnswerPayloadParser.InvalidAnswerPayloadException.class)
                .hasMessageContaining("合法 JSON");
        assertThatThrownBy(() -> parser.parse("[]"))
                .isInstanceOf(AnswerPayloadParser.InvalidAnswerPayloadException.class)
                .hasMessageContaining("JSON 对象");
        assertThatThrownBy(() -> parser.parse("{\"usedFactIds\":\"11\"}"))
                .isInstanceOf(AnswerPayloadParser.InvalidAnswerPayloadException.class)
                .hasMessageContaining("usedFactIds");
    }
}
