package com.interviewcopilot.health;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.Executor;

import org.apache.catalina.startup.Tomcat;
import org.apache.coyote.AbstractProtocol;
import org.apache.coyote.ProtocolHandler;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.web.context.WebServerApplicationContext;
import org.springframework.boot.web.embedded.tomcat.TomcatWebServer;
import org.springframework.core.env.Environment;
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
 *
 * <p>命名说明：V0.1 未引入 maven-failsafe-plugin，集成测试统一由 Surefire 执行，
 * 故类名以 {@code Test} 结尾（TASK-013 引入 failsafe 后可拆分）。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class HealthEndpointTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private Environment environment;

    @Autowired
    private org.springframework.context.ApplicationContext applicationContext;

    private String url(String path) {
        return "http://127.0.0.1:" + port + path;
    }

    @Test
    void healthReturnsUpWithExpectedFields() {
        ResponseEntity<HealthController.HealthResponse> response =
                restTemplate.getForEntity(
                        url("/api/v1/health"), HealthController.HealthResponse.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);

        HealthController.HealthResponse body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body.status()).isEqualTo("UP");
        assertThat(body.version()).isEqualTo("0.1.0");
        // TASK-007 前数据库未接入，允许 DOWN
        assertThat(body.db()).isIn("DOWN", "UP");
        // ISO-8601 UTC，毫秒精度，形如 2026-12-02T01:02:03.456Z
        assertThat(body.startedAt()).matches("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{3}Z$");
    }

    @Test
    void contextPathPrefixIsApplied() {
        assertThat(port).isGreaterThan(0);

        // 带 /api/v1 前缀：命中
        ResponseEntity<String> prefixed = restTemplate.getForEntity(url("/api/v1/health"), String.class);
        assertThat(prefixed.getStatusCode()).isEqualTo(HttpStatus.OK);

        // 不带前缀：不应命中（证明前缀由 context-path 提供，而非 Controller 路径重复拼接）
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

    /**
     * 运行时断言：请求处理使用虚拟线程。
     *
     * <p>{@code spring.threads.virtual.enabled=true} 时，Spring Boot 3.5 会把 Tomcat 协议处理器的
     * 执行器替换为 Tomcat 原生虚拟线程执行器
     * {@code org.apache.tomcat.util.threads.VirtualThreadExecutor}（请求线程名形如
     * {@code tomcat-handler-N}）。该类只用于虚拟线程场景，因此断言其类型即可证明虚拟线程已启用。
     */
    @Test
    void requestHandlingUsesVirtualThreads() {
        WebServerApplicationContext webContext =
                (WebServerApplicationContext) this.applicationContext;

        assertThat(webContext.getWebServer()).isInstanceOf(TomcatWebServer.class);
        Tomcat tomcat = ((TomcatWebServer) webContext.getWebServer()).getTomcat();

        ProtocolHandler protocolHandler = tomcat.getConnector().getProtocolHandler();
        assertThat(protocolHandler).isInstanceOf(AbstractProtocol.class);

        Executor executor = ((AbstractProtocol<?>) protocolHandler).getExecutor();
        assertThat(executor)
                .as("Tomcat 请求执行器应为虚拟线程执行器")
                .isNotNull();
        assertThat(executor.getClass().getName())
                .as("必须为 VirtualThreadExecutor（虚拟线程执行器），实际：%s", executor.getClass().getName())
                .isEqualTo("org.apache.tomcat.util.threads.VirtualThreadExecutor");
    }
}
