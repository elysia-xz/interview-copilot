package com.interviewcopilot.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.interviewcopilot.chat.dto.SessionCreateRequest;
import com.interviewcopilot.chat.dto.SessionResponse;
import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;

/**
 * IT-SESS-001 / UT-SESS-001：会话 CRUD 全链路、分页搜索、归档过滤、seq 分配与清空。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ChatSessionEndpointTest {

    private static final String TOKEN = "test-local-token-0123456789abcdef";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private SessionService sessionService;

    @Autowired
    private MessageService messageService;

    @Autowired
    private JdbcTemplate jdbc;

    // ---- 创建 ----

    @Test
    void createAppliesDefaults() throws Exception {
        mockMvc.perform(post("/chat/sessions").header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").isNumber())
                .andExpect(jsonPath("$.data.title").value("新会话"))
                .andExpect(jsonPath("$.data.scene").value("QA"))
                .andExpect(jsonPath("$.data.promptCode").value("QA_DEFAULT"))
                .andExpect(jsonPath("$.data.messageCount").value(0))
                .andExpect(jsonPath("$.data.pinned").value(false))
                .andExpect(jsonPath("$.data.archived").value(false))
                .andExpect(jsonPath("$.data.createdAt").isNotEmpty());
    }

    @Test
    void createWithExplicitFields() {
        SessionResponse session = sessionService.create(
                new SessionCreateRequest("JVM 内存模型", "QA", null, "deepseek-chat", "QA_DEFAULT"));

        assertThat(session.title()).isEqualTo("JVM 内存模型");
        assertThat(session.modelKey()).isEqualTo("deepseek-chat");
    }

    @Test
    void invalidSceneRejected() {
        assertThatThrownBy(() -> sessionService.create(
                new SessionCreateRequest("t", "NOT_A_SCENE", null, null, null)))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> {
                    BusinessException ex = (BusinessException) error;
                    assertThat(ex.code()).isEqualTo(ErrorCode.COMMON_VALIDATION_FAILED);
                    assertThat(String.valueOf(ex.details())).contains("scene");
                });
    }

    @Test
    void titleTooLongRejectedByBeanValidation() throws Exception {
        String body = "{\"title\":\"" + "x".repeat(101) + "\"}";
        mockMvc.perform(post("/chat/sessions").header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
    }

    // ---- 列表 / 分页 / 搜索 / 归档 ----

    @Test
    void listReturnsPageShapeAndSortsPinnedFirst() {
        SessionResponse older = sessionService.create(new SessionCreateRequest("旧会话", "QA", null, null, null));
        SessionResponse pinned = sessionService.create(new SessionCreateRequest("置顶会话", "QA", null, null, null));
        sessionService.update(pinned.id(), new com.interviewcopilot.chat.dto.SessionUpdateRequest(
                null, true, null, null));

        var page = sessionService.list(1, 20, null, null);

        assertThat(page.total()).isGreaterThanOrEqualTo(2);
        assertThat(page.page()).isEqualTo(1);
        assertThat(page.size()).isEqualTo(20);
        assertThat(page.items().get(0).id()).as("置顶排最前").isEqualTo(pinned.id());
        assertThat(page.items()).extracting(SessionResponse::id).contains(older.id());
    }

    @Test
    void keywordMatchesTitleSubstring() {
        sessionService.create(new SessionCreateRequest("JVM 内存模型", "QA", null, null, null));
        sessionService.create(new SessionCreateRequest("MySQL 索引", "QA", null, null, null));

        var page = sessionService.list(1, 20, "JVM", null);

        assertThat(page.items()).extracting(SessionResponse::title).containsExactly("JVM 内存模型");
        assertThat(page.total()).isEqualTo(1);
    }

    @Test
    void keywordWildcardIsTreatedLiterally() {
        sessionService.create(new SessionCreateRequest("普通标题", "QA", null, null, null));

        // 用户输入 "%" 不应匹配全部
        var page = sessionService.list(1, 20, "%", null);
        assertThat(page.items()).isEmpty();
    }

    @Test
    void archivedFilterSeparatesBothKinds() {
        SessionResponse active = sessionService.create(new SessionCreateRequest("活跃", "QA", null, null, null));
        SessionResponse archived = sessionService.create(new SessionCreateRequest("归档", "QA", null, null, null));
        sessionService.update(archived.id(), new com.interviewcopilot.chat.dto.SessionUpdateRequest(
                null, null, true, null));

        var activePage = sessionService.list(1, 100, null, false);
        var archivedPage = sessionService.list(1, 100, null, true);

        assertThat(activePage.items()).extracting(SessionResponse::id).contains(active.id());
        assertThat(activePage.items()).extracting(SessionResponse::id).doesNotContain(archived.id());
        assertThat(archivedPage.items()).extracting(SessionResponse::id).containsExactly(archived.id());
    }

    @Test
    void pagingLimitsResultsAndKeepsTotal() {
        for (int i = 0; i < 5; i++) {
            sessionService.create(new SessionCreateRequest("p" + i, "QA", null, null, null));
        }

        var first = sessionService.list(1, 2, null, null);
        var second = sessionService.list(2, 2, null, null);

        assertThat(first.items()).hasSize(2);
        assertThat(second.items()).hasSize(2);
        assertThat(first.total()).isEqualTo(second.total());
        assertThat(first.items()).extracting(SessionResponse::id)
                .doesNotContainAnyElementsOf(second.items().stream().map(SessionResponse::id).toList());
    }

    // ---- 详情 / 更新 ----

    @Test
    void detailReturnsSession() throws Exception {
        SessionResponse session = sessionService.create(new SessionCreateRequest("详情", "QA", null, null, null));

        mockMvc.perform(get("/chat/sessions/" + session.id()).header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("详情"));
    }

    @Test
    void detailOfMissingSessionReturns404() throws Exception {
        mockMvc.perform(get("/chat/sessions/999999").header("X-ICP-Token", TOKEN))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("COMMON_NOT_FOUND"));
    }

    @Test
    void patchRenamesPinsAndArchives() throws Exception {
        SessionResponse session = sessionService.create(new SessionCreateRequest("原名", "QA", null, null, null));

        mockMvc.perform(patch("/chat/sessions/" + session.id()).header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"新名\",\"pinned\":true,\"archived\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("新名"))
                .andExpect(jsonPath("$.data.pinned").value(true))
                .andExpect(jsonPath("$.data.archived").value(true));
    }

    @Test
    void patchDoesNotChangeLastMessageAt() {
        SessionResponse session = sessionService.create(new SessionCreateRequest("t", "QA", null, null, null));
        messageService.append(session.id(), "user", "问题", "COMPLETED");
        SessionResponse withMessage = sessionService.get(session.id());
        String lastMessageAt = withMessage.lastMessageAt();
        assertThat(lastMessageAt).isNotNull();

        sessionService.update(session.id(),
                new com.interviewcopilot.chat.dto.SessionUpdateRequest("改名", null, null, null));

        assertThat(sessionService.get(session.id()).lastMessageAt()).isEqualTo(lastMessageAt);
    }

    @Test
    void patchWithSystemPromptAndClear() {
        SessionResponse session = sessionService.create(new SessionCreateRequest("t", "QA", null, null, null));

        sessionService.update(session.id(), new com.interviewcopilot.chat.dto.SessionUpdateRequest(
                null, null, null,
                new com.interviewcopilot.chat.dto.SessionUpdateRequest.SystemPromptPatch("自定义提示")));
        assertThat(sessionService.get(session.id()).systemPrompt()).isEqualTo("自定义提示");

        sessionService.update(session.id(), new com.interviewcopilot.chat.dto.SessionUpdateRequest(
                null, null, null,
                new com.interviewcopilot.chat.dto.SessionUpdateRequest.SystemPromptPatch(null)));
        assertThat(sessionService.get(session.id()).systemPrompt()).isNull();
    }

    @Test
    void emptyPatchRejected() throws Exception {
        SessionResponse session = sessionService.create(new SessionCreateRequest("t", "QA", null, null, null));

        mockMvc.perform(patch("/chat/sessions/" + session.id()).header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("COMMON_VALIDATION_FAILED"));
    }

    // ---- 删除级联 ----

    @Test
    void deleteCascadesMessages() throws Exception {
        SessionResponse session = sessionService.create(new SessionCreateRequest("删除", "QA", null, null, null));
        messageService.append(session.id(), "user", "a", "COMPLETED");
        messageService.append(session.id(), "assistant", "b", "COMPLETED");

        mockMvc.perform(delete("/chat/sessions/" + session.id()).header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deleted").value(true));

        Integer remaining = jdbc.queryForObject(
                "SELECT COUNT(*) FROM chat_message WHERE session_id = ?", Integer.class, session.id());
        assertThat(remaining).isZero();
    }

    @Test
    void deleteMissingSessionReturns404() throws Exception {
        mockMvc.perform(delete("/chat/sessions/999999").header("X-ICP-Token", TOKEN))
                .andExpect(status().isNotFound());
    }

    // ---- 消息 seq / 计数 ----

    @Test
    void seqStartsAtOneAndIncrements() {
        SessionResponse session = sessionService.create(new SessionCreateRequest("seq", "QA", null, null, null));

        assertThat(messageService.append(session.id(), "user", "q1", "COMPLETED")).isEqualTo(1);
        assertThat(messageService.append(session.id(), "assistant", "a1", "COMPLETED")).isEqualTo(2);
        assertThat(messageService.append(session.id(), "user", "q2", "COMPLETED")).isEqualTo(3);
    }

    @Test
    void seqIsScopedPerSession() {
        SessionResponse a = sessionService.create(new SessionCreateRequest("A", "QA", null, null, null));
        SessionResponse b = sessionService.create(new SessionCreateRequest("B", "QA", null, null, null));

        messageService.append(a.id(), "user", "a1", "COMPLETED");
        messageService.append(a.id(), "user", "a2", "COMPLETED");

        assertThat(messageService.append(b.id(), "user", "b1", "COMPLETED")).isEqualTo(1);
    }

    @Test
    void afterSeqReturnsOnlyNewerMessages() throws Exception {
        SessionResponse session = sessionService.create(new SessionCreateRequest("增量", "QA", null, null, null));
        messageService.append(session.id(), "user", "m1", "COMPLETED");
        messageService.append(session.id(), "assistant", "m2", "COMPLETED");
        messageService.append(session.id(), "user", "m3", "COMPLETED");

        mockMvc.perform(get("/chat/sessions/" + session.id() + "/messages")
                        .param("afterSeq", "1").header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(2))
                .andExpect(jsonPath("$.data.items[0].seq").value(2))
                .andExpect(jsonPath("$.data.items[1].seq").value(3));
    }

    @Test
    void negativeAfterSeqRejected() throws Exception {
        SessionResponse session = sessionService.create(new SessionCreateRequest("t", "QA", null, null, null));

        mockMvc.perform(get("/chat/sessions/" + session.id() + "/messages")
                        .param("afterSeq", "-1").header("X-ICP-Token", TOKEN))
                .andExpect(status().isBadRequest());
    }

    @Test
    void messageCountTracksAppendsAndClear() {
        SessionResponse session = sessionService.create(new SessionCreateRequest("count", "QA", null, null, null));
        messageService.append(session.id(), "user", "a", "COMPLETED");
        messageService.append(session.id(), "assistant", "b", "COMPLETED");

        assertThat(sessionService.get(session.id()).messageCount()).isEqualTo(2);
        assertThat(sessionService.get(session.id()).lastMessageAt()).isNotNull();

        int deleted = messageService.clear(session.id());

        assertThat(deleted).isEqualTo(2);
        assertThat(sessionService.get(session.id()).messageCount()).isZero();
        assertThat(sessionService.get(session.id()).lastMessageAt()).isNull();
        assertThat(messageService.list(session.id(), null)).isEmpty();
    }

    @Test
    void clearResetsSeqToOne() {
        SessionResponse session = sessionService.create(new SessionCreateRequest("reset", "QA", null, null, null));
        messageService.append(session.id(), "user", "a", "COMPLETED");
        messageService.append(session.id(), "assistant", "b", "COMPLETED");

        messageService.clear(session.id());

        assertThat(messageService.append(session.id(), "user", "c", "COMPLETED")).isEqualTo(1);
    }

    @Test
    void clearMessagesEndpointReturnsCount() throws Exception {
        SessionResponse session = sessionService.create(new SessionCreateRequest("t", "QA", null, null, null));
        messageService.append(session.id(), "user", "a", "COMPLETED");

        mockMvc.perform(delete("/chat/sessions/" + session.id() + "/messages")
                        .header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sessionId").value(session.id()))
                .andExpect(jsonPath("$.data.deletedCount").value(1));
    }

    @Test
    void chatEndpointsRequireToken() throws Exception {
        mockMvc.perform(get("/chat/sessions")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/chat/sessions").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }
}
