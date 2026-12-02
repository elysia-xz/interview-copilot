package com.interviewcopilot;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Interview Copilot 本地后端服务启动类。
 *
 * <p>说明：
 * <ul>
 *   <li>仅监听 127.0.0.1，端口来自 {@code ICP_PORT}（默认 18765），见 {@code application.yml}。</li>
 *   <li>上下文路径统一为 {@code /api/v1}，Controller 内只声明相对路径（如 {@code /health}），
 *       避免与前缀重复拼接。</li>
 *   <li>{@code @ConfigurationPropertiesScan} 启用 {@code AppProperties} 等配置绑定。</li>
 *   <li>{@code @MapperScan} 扫描 {@code com.interviewcopilot} 下所有 {@code @Mapper}（TASK-007）。</li>
 * </ul>
 */
@SpringBootApplication
@ConfigurationPropertiesScan
@MapperScan("com.interviewcopilot")
public class InterviewCopilotApplication {

    public static void main(String[] args) {
        SpringApplication.run(InterviewCopilotApplication.class, args);
    }
}
