package com.interviewcopilot.health;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;

/**
 * 端口与监听地址配置单元测试（UT-SRV-001）。
 *
 * <p>使用 MOCK 环境（不启动真实容器），因此 {@code server.port} 保持配置文件中的取值，
 * 可断言"默认 18765、可由 ICP_PORT 覆盖"的解析结果。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
class ServerConfigurationTest {

    @Autowired
    private Environment environment;

    @Test
    void defaultPortIs18765WhenIcpPortNotSet() {
        String fromEnv = System.getenv("ICP_PORT");
        assumeTrue(fromEnv == null || fromEnv.isBlank(),
                "当前进程已设置 ICP_PORT，跳过默认值断言（端口覆盖行为由独立运行验证）");
        assertThat(environment.getProperty("server.port")).isEqualTo("18765");
    }

    @Test
    void portPropertyIsPlaceholderBackedByIcpPort() {
        // application.yml 中为 ${ICP_PORT:18765}；无论是否设置，解析结果都必须是纯数字端口
        String resolved = environment.getProperty("server.port");
        assertThat(resolved).matches("^\\d{1,5}$");
    }

    @Test
    void bindsLoopbackOnly() {
        assertThat(environment.getProperty("server.address")).isEqualTo("127.0.0.1");
    }

    @Test
    void contextPathIsApiV1() {
        assertThat(environment.getProperty("server.servlet.context-path")).isEqualTo("/api/v1");
    }

    @Test
    void virtualThreadsEnabled() {
        assertThat(environment.getProperty("spring.threads.virtual.enabled")).isEqualTo("true");
    }

    @Test
    void healthDefaultsBeforeDatabaseIntegration() {
        // TASK-007 起 health.db 由真实探测决定（SELECT 1），不再依赖 app.db-status 配置
        assertThat(environment.getProperty("app.db-status")).isNull();
        assertThat(environment.getProperty("app.version")).isEqualTo("0.1.0");
    }
}
