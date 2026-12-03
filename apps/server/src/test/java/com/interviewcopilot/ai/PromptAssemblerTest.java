package com.interviewcopilot.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.interviewcopilot.common.config.AppProperties;
import com.interviewcopilot.prompt.PromptService;
import com.interviewcopilot.prompt.dto.PromptTemplateResponse;
import com.interviewcopilot.provider.entity.AiModel;
import com.interviewcopilot.provider.repository.AiModelMapper;

/**
 * UT-PROMPT-001/002/003：模板优先级、变量替换、上下文筛选与截断、token 估算一致性。
 */
class PromptAssemblerTest {

    private PromptService promptService;
    private AiModelMapper modelMapper;
    private AppProperties properties;
    private PromptAssembler assembler;

    private static final String TEMPLATE =
            "场景：{{scene}}\n问题：{{question}}\n上下文：\n{{context}}\n未知：{{unknownVar}}";

    @BeforeEach
    void setUp() {
        promptService = mock(PromptService.class);
        modelMapper = mock(AiModelMapper.class);
        properties = new AppProperties();
        assembler = new PromptAssembler(promptService, modelMapper, new TokenEstimator(), properties);

        when(promptService.findByCode("QA_DEFAULT"))
                .thenReturn(template("QA_DEFAULT", "QA", TEMPLATE));
        when(promptService.findByCode("MOCK_INTERVIEWER"))
                .thenReturn(template("MOCK_INTERVIEWER", "MOCK_INTERVIEW",
                        "面试官模式 {{scene}} / {{question}}"));
        when(promptService.defaultTemplate()).thenReturn(template("QA_DEFAULT", "QA", TEMPLATE));
    }

    private static PromptTemplateResponse template(String code, String scene, String content) {
        return new PromptTemplateResponse(
                1L, code, code, scene, content,
                List.of("question", "context", "scene"), true, null, null);
    }

    private static AiModel model(Integer contextWindow) {
        AiModel model = new AiModel();
        model.setModelKey("m");
        model.setContextWindow(contextWindow);
        return model;
    }

    private List<PromptAssembler.HistoryMessage> history(String... contents) {
        List<PromptAssembler.HistoryMessage> list = new ArrayList<>();
        long seq = 1;
        for (String content : contents) {
            list.add(new PromptAssembler.HistoryMessage(seq++, "user", content));
        }
        return list;
    }

    // ---- 模板优先级 ----

    @Test
    void sessionSystemPromptOverridesTemplate() {
        AssembledPrompt result = assembler.assemble(
                "会话级覆盖提示词", "QA_DEFAULT", "QA", "问题", history(), null);

        assertThat(result.systemPrompt()).isEqualTo("会话级覆盖提示词");
        assertThat(result.templateCode()).isNull();
    }

    @Test
    void promptCodeTemplateUsedWhenNoOverride() {
        AssembledPrompt result = assembler.assemble(
                null, "MOCK_INTERVIEWER", "MOCK_INTERVIEW", "自我介绍", history(), null);

        assertThat(result.systemPrompt()).contains("面试官模式 MOCK_INTERVIEW");
        assertThat(result.templateCode()).isEqualTo("MOCK_INTERVIEWER");
    }

    @Test
    void fallsBackToDefaultTemplateWhenCodeMissing() {
        when(promptService.findByCode(anyString())).thenReturn(null);

        AssembledPrompt result = assembler.assemble(null, "NOPE", "QA", "q", history(), null);

        assertThat(result.templateCode()).isEqualTo("QA_DEFAULT");
    }

    // ---- 变量替换 ----

    @Test
    void replacesKnownVariables() {
        AssembledPrompt result = assembler.assemble(
                null, "QA_DEFAULT", "QA", "什么是 volatile", history("你好"), null);

        assertThat(result.systemPrompt()).contains("场景：QA");
        assertThat(result.systemPrompt()).contains("问题：什么是 volatile");
        assertThat(result.systemPrompt()).contains("user: 你好");
    }

    @Test
    void unknownVariablePreservedWithoutThrowing() {
        AssembledPrompt result = assembler.assemble(
                null, "QA_DEFAULT", "QA", "q", history(), null);

        assertThat(result.systemPrompt()).contains("{{unknownVar}}");
    }

    @Test
    void emptyHistoryRendersPlaceholder() {
        AssembledPrompt result = assembler.assemble(null, "QA_DEFAULT", "QA", "q", history(), null);
        assertThat(result.systemPrompt()).contains("（无）");
    }

    // ---- 上下文筛选与条数 ----

    @Test
    void keepsOnlyLastNHistoryMessagesInAscendingOrder() {
        properties.getChat().setContextMessageLimit(3);
        List<PromptAssembler.HistoryMessage> messages = history("m1", "m2", "m3", "m4", "m5");

        AssembledPrompt result = assembler.assemble(null, "QA_DEFAULT", "QA", "q", messages, null);

        assertThat(result.messages()).hasSize(3);
        assertThat(result.messages()).extracting(AssembledPrompt.ChatTurn::content)
                .containsExactly("m3", "m4", "m5");
    }

    @Test
    void contextLimitChangesWithSetting() {
        List<PromptAssembler.HistoryMessage> messages = history("a", "b", "c", "d");

        properties.getChat().setContextMessageLimit(2);
        assertThat(assembler.assemble(null, "QA_DEFAULT", "QA", "q", messages, null).messages())
                .hasSize(2);

        properties.getChat().setContextMessageLimit(4);
        assertThat(assembler.assemble(null, "QA_DEFAULT", "QA", "q", messages, null).messages())
                .hasSize(4);
    }

    @Test
    void emptyContentMessagesAreSkipped() {
        List<PromptAssembler.HistoryMessage> messages = List.of(
                new PromptAssembler.HistoryMessage(1, "user", "有效"),
                new PromptAssembler.HistoryMessage(2, "assistant", ""),
                new PromptAssembler.HistoryMessage(3, "user", "也有效"));

        AssembledPrompt result = assembler.assemble(null, "QA_DEFAULT", "QA", "q", messages, null);

        assertThat(result.messages()).hasSize(2);
    }

    // ---- 预算截断 ----

    @Test
    void truncatesOldestMessagesWhenOverBudget() {
        // context_window=30 → 预算 = 30*4-4 = 116 字符（模板本身约 70 字符）
        when(modelMapper.findFirstByModelKey("m")).thenReturn(model(30));

        List<PromptAssembler.HistoryMessage> messages = List.of(
                new PromptAssembler.HistoryMessage(1, "user", "旧".repeat(50)),
                new PromptAssembler.HistoryMessage(2, "user", "新".repeat(5)));

        AssembledPrompt result = assembler.assemble(null, "QA_DEFAULT", "QA", "q", messages, "m");

        assertThat(result.truncated()).isTrue();
        assertThat(result.droppedMessages()).isGreaterThanOrEqualTo(1);
        assertThat(result.totalChars()).isLessThanOrEqualTo(116);
        assertThat(result.messages()).extracting(AssembledPrompt.ChatTurn::content)
                .doesNotContain("旧".repeat(50));
    }

    @Test
    void unknownContextWindowUsesConservativeDefault() {
        when(modelMapper.findFirstByModelKey("m")).thenReturn(model(null));

        AssembledPrompt result = assembler.assemble(
                null, "QA_DEFAULT", "QA", "q", history("短消息"), "m");

        // 默认 8192 token → 远大于本条消息，不截断
        assertThat(result.truncated()).isFalse();
        assertThat(result.messages()).hasSize(1);
    }

    @Test
    void noTruncationWhenWithinBudget() {
        when(modelMapper.findFirstByModelKey("m")).thenReturn(model(8_000));

        AssembledPrompt result = assembler.assemble(
                null, "QA_DEFAULT", "QA", "q", history("a", "b"), "m");

        assertThat(result.truncated()).isFalse();
        assertThat(result.droppedMessages()).isZero();
    }

    // ---- token 估算 ----

    @Test
    void estimatedTokensMatchCeilDivFour() {
        when(modelMapper.findFirstByModelKey("m")).thenReturn(model(8_000));

        AssembledPrompt result = assembler.assemble(
                null, "QA_DEFAULT", "QA", "12345678", history("abcd"), "m");

        int expected = (result.totalChars() + 3) / 4;
        assertThat(result.estimatedTokens()).isEqualTo(expected);
        assertThat(result.totalChars()).isGreaterThan(0);
    }

    @Test
    void withQuestionAppendsCurrentQuestionLast() {
        AssembledPrompt result = assembler.assemble(
                null, "QA_DEFAULT", "QA", "当前问题", history("历史"), null);

        List<AssembledPrompt.ChatTurn> all = result.withQuestion();
        assertThat(all).hasSize(2);
        assertThat(all.get(all.size() - 1).content()).isEqualTo("当前问题");
        assertThat(all.get(all.size() - 1).role()).isEqualTo("user");
    }
}
