package com.interviewcopilot.provider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import com.interviewcopilot.provider.dto.ProviderCreateRequest;
import com.interviewcopilot.provider.dto.ProviderResponse;
import com.interviewcopilot.security.credential.CredentialService;
import com.interviewcopilot.support.StubCredentialService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * IT-AI-003：{@code POST /providers/{id}/models/sync} 通过真实适配器接口完成 upsert。
 *
 * <p>覆盖：首次导入、重复同步（imported=0）、远端改名只更新展示名、上游失败整批回滚。
 * 凭据用 Mock 提供（理由同 {@code ProviderProbeEndpointTest}：避免与孤儿清理跨类干扰，
 * 凭据真实读写由 TASK-015/016 专项测试覆盖）。
 */
@SpringBootTest(properties = {
        "app.ai.connect-timeout-ms=800",
        "app.ai.first-byte-timeout-ms=1200",
        "app.ai.idle-timeout-ms=1200",
        "app.ai.total-timeout-ms=2000",
        "spring.main.allow-bean-definition-overriding=true"
})
@AutoConfigureMockMvc
@Import(StubCredentialService.Config.class)
@EnabledOnOs(OS.WINDOWS)
class ModelSyncAdapterTest {

    private static final String TOKEN = "test-local-token-0123456789abcdef";
    private static final String API_KEY = "sk-sync-adapter-1234";

    private static HttpServer stub;
    private static String baseUrl;
    private static volatile String openaiModelsBody =
            "{\"data\":[{\"id\":\"sync-model-a\"},{\"id\":\"sync-model-b\"}]}";
    private static volatile int openaiStatus = 200;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProviderService providerService;

    @Autowired
    private ModelService modelService;

    @Autowired
    private StubCredentialService credentialService;

    private final List<ProviderResponse> created = new ArrayList<>();

    @BeforeAll
    static void startStub() throws IOException {
        stub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        stub.createContext("/", ModelSyncAdapterTest::handle);
        stub.setExecutor(Executors.newFixedThreadPool(4));
        stub.start();
        baseUrl = "http://127.0.0.1:" + stub.getAddress().getPort();
    }

    @AfterAll
    static void stopStub() {
        if (stub != null) {
            stub.stop(0);
        }
    }

    @BeforeEach
    void resetCredentials() {
        credentialService.reset();
    }

    private static void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        if (!path.endsWith("/models")) {
            exchange.sendResponseHeaders(404, -1);
            exchange.close();
            return;
        }
        byte[] payload = openaiModelsBody.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(openaiStatus, openaiStatus == 200 ? payload.length : -1);
        if (openaiStatus == 200) {
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(payload);
            }
        } else {
            exchange.close();
        }
    }

    @AfterEach
    void tearDown() {
        openaiModelsBody = "{\"data\":[{\"id\":\"sync-model-a\"},{\"id\":\"sync-model-b\"}]}";
        openaiStatus = 200;
        for (ProviderResponse provider : created) {
            try {
                providerService.delete(provider.id());
            } catch (RuntimeException ignored) {
                // 已删除或不存在
            }
        }
        created.clear();
    }

    private long createProvider() {
        String code = "sync-ad-" + UUID.randomUUID().toString().substring(0, 8);
        ProviderResponse provider = providerService.create(new ProviderCreateRequest(
                code, "同步联动", "OPENAI_COMPATIBLE", baseUrl + "/sync",
                API_KEY, null, true, 950));
        created.add(provider);
        return provider.id();
    }

    @Test
    void firstSyncImportsModelsThroughAdapter() throws Exception {
        long providerId = createProvider();

        mockMvc.perform(post("/providers/" + providerId + "/models/sync")
                        .header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.imported").value(2))
                .andExpect(jsonPath("$.data.updated").value(0))
                .andExpect(jsonPath("$.data.items[0].modelKey").value("sync-model-a"));

        assertThat(modelService.listByProvider(providerId))
                .extracting(m -> m.modelKey())
                .containsExactlyInAnyOrder("sync-model-a", "sync-model-b");
        // 首个模型自动成为默认
        assertThat(modelService.listByProvider(providerId))
                .filteredOn(m -> m.isDefault()).hasSize(1);
    }

    @Test
    void secondSyncIsIdempotent() throws Exception {
        long providerId = createProvider();
        mockMvc.perform(post("/providers/" + providerId + "/models/sync")
                .header("X-ICP-Token", TOKEN)).andExpect(status().isOk());

        mockMvc.perform(post("/providers/" + providerId + "/models/sync")
                        .header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.imported").value(0))
                .andExpect(jsonPath("$.data.updated").value(0));

        assertThat(modelService.listByProvider(providerId)).hasSize(2);
    }

    @Test
    void remoteRenameUpdatesOnlyDisplayName() throws Exception {
        long providerId = createProvider();
        mockMvc.perform(post("/providers/" + providerId + "/models/sync")
                .header("X-ICP-Token", TOKEN)).andExpect(status().isOk());

        openaiModelsBody = "{\"data\":[{\"id\":\"sync-model-a\",\"name\":\"A 新版\"},"
                + "{\"id\":\"sync-model-b\"}]}";

        mockMvc.perform(post("/providers/" + providerId + "/models/sync")
                        .header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.imported").value(0))
                .andExpect(jsonPath("$.data.updated").value(1));
    }

    @Test
    void upstreamFailureRollsBackWholeBatch() throws Exception {
        long providerId = createProvider();
        int before = modelService.listByProvider(providerId).size();

        openaiStatus = 500;

        mockMvc.perform(post("/providers/" + providerId + "/models/sync")
                        .header("X-ICP-Token", TOKEN))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.error.code").value("AI_PROVIDER_CONNECT_FAILED"));

        assertThat(modelService.listByProvider(providerId))
                .as("失败不应产生半更新")
                .hasSize(before);
    }

    @Test
    void authFailurePropagatesToEndpoint() throws Exception {
        long providerId = createProvider();
        openaiStatus = 401;

        mockMvc.perform(post("/providers/" + providerId + "/models/sync")
                        .header("X-ICP-Token", TOKEN))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.error.code").value("AI_PROVIDER_AUTH_FAILED"));
    }

    @Test
    void syncWithoutCredentialIsRejected() throws Exception {
        String code = "sync-nokey-" + UUID.randomUUID().toString().substring(0, 6);
        ProviderResponse provider = providerService.create(new ProviderCreateRequest(
                code, "无 Key", "OPENAI_COMPATIBLE", baseUrl + "/sync", null, null, true, 0));
        created.add(provider);
        // 模拟"凭据已被删除/未配置"
        credentialService.block(code);

        mockMvc.perform(post("/providers/" + provider.id() + "/models/sync")
                        .header("X-ICP-Token", TOKEN))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("CONFIG_KEY_UNAVAILABLE"));
    }

    @Test
    void emptyRemoteListImportsNothing() throws Exception {
        long providerId = createProvider();
        openaiModelsBody = "{\"data\":[]}";

        mockMvc.perform(post("/providers/" + providerId + "/models/sync")
                        .header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.imported").value(0))
                .andExpect(jsonPath("$.data.items.length()").value(0));
    }

    @Test
    void syncRequiresToken() throws Exception {
        long providerId = createProvider();

        mockMvc.perform(post("/providers/" + providerId + "/models/sync"))
                .andExpect(status().isUnauthorized());
    }
}
