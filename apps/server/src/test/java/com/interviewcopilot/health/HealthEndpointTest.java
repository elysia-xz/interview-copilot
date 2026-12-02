package com.interviewcopilot.health;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * 健康检查端点集成测试（IT-SRV-001）。
 *
 * <p>使用真实 Web 容器（RANDOM_PORT），{@code server.servlet.context-path=/api/v1} 被真实应用。
 *
 * <p><b>注意</b>：Spring Boot 的 {@code TestRestTemplate} 会把 {@code server.servlet.context-path}
 * 追加到根 URI 上，因此相对路径 {@code /health} 实际请求的是 {@code /api/v1/health}。
 * 为避免歧义，本测试统一使用<b>绝对 URL</b>，从而显式验证"前缀是否生效"。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class HealthEndpointTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private Environment environment;

    private String url(String path) {
        return "http://127.0.0.1:" + port + path;
    }

    private ResponseEntity<Map<String, Object>> getHealth() {
        return restTemplate.exchange(
                url("/api/v1/health"),
                HttpMethod.GET,
                null,
                new ParameterizedTypeReference<Map<String, Object>>() { });
    }

    @Test
    @SuppressWarnings("unchecked")
    void healthReturnsEnvelopeWithExpectedFields() {
        ResponseEntity<Map<String, Object>> response = getHealth();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> body = response.getBody();
        assertThat(body).isNotNull();
        // 统一信封（TASK-006）
        assertThat(body.get("success")).isEqualTo(true);
        assertThat(body.get("error")).isNull();
        assertThat((String) body.get("traceId")).isNotBlank();

        Map<String, Object> data = (Map<String, Object>) body.get("data");
        assertThat(data).isNotNull();
        assertThat(data.get("status")).isEqualTo("UP");
        assertThat(data.get("version")).isEqualTo("0.1.0");
        // TASK-007 前数据库未接入，允许 DOWN
        assertThat(data.get("db")).isIn("DOWN", "UP");
        assertThat((String) data.get("startedAt"))
                .matches("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{3}Z$");
    }

    @Test
    void healthResponseCarriesTraceIdHeader() {
        ResponseEntity<Map<String, Object>> response = getHealth();
        assertThat(response.getHeaders().getFirst("X-Trace-Id")).isNotBlank();
    }

    @Test
    void contextPathPrefixIsApplied() {
        assertThat(port).isGreaterThan(0);

        // 带 /api/v1 前缀：命中
        ResponseEntity<String> prefixed = restTemplate.getForEntity(url("/api/v1/health"), String.class);
        assertThat(prefixed.getStatusCode()).isEqualTo(HttpStatus.OK);

        // 不带前缀：不命中（证明前缀由 context-path 提供，而非 Controller 路径重复拼接）
        ResponseEntity<String> unprefixed = restTemplate.getForEntity(url("/health"), String.class);
        assertThat(unprefixed.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void serverConfigurationMatchesBaseline() {
        assertThat(environment.getProperty("server.address")).isEqualTo("127.0.0.1");
        assertThat(environment.getProperty("server.servlet.context-path")).isEqualTo("/api/v1");
        assertThat(environment.getProperty("spring.threads.virtual.enabled")).isEqualTo("true");
        assertThat(environment.getProperty("spring.application.name"))
                .isEqualTo("interview-copilot-server");
    }

    @Test
    void requestHandlingUsesVirtualThreads() {
        var webContext =
                (org.springframework.boot.web.context.WebServerApplicationContext) this.applicationContext;

        assertThat(webContext.getWebServer())
                .isInstanceOf(org.springframework.boot.web.embedded.tomcat.TomcatWebServer.class);
        var tomcat = ((org.springframework.boot.web.embedded.tomcat.TomcatWebServer) webContext.getWebServer())
                .getTomcat();

        var protocolHandler = tomcat.getConnector().getProtocolHandler();
        assertThat(protocolHandler).isInstanceOf(org.apache.coyote.AbstractProtocol.class);

        var executor = ((org.apache.coyote.AbstractProtocol<?>) protocolHandler).getExecutor();
        assertThat(executor).as("Tomcat 请求执行器应为虚拟线程执行器").isNotNull();
        assertThat(executor.getClass().getName())
                .as("必须为 VirtualThreadExecutor（虚拟线程执行器），实际：%s", executor.getClass().getName())
                .isEqualTo("org.apache.tomcat.util.threads.VirtualThreadExecutor");
    }

    @Autowired
    private org.springframework.context.ApplicationContext applicationContext;
}
