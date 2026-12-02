package com.interviewcopilot;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Interview Copilot 本地后端服务启动类。
 *
 * <p>说明（TASK-005）：
 * <ul>
 *   <li>仅监听 127.0.0.1，端口来自 {@code ICP_PORT}（默认 18765），见 {@code application.yml}。</li>
 *   <li>上下文路径统一为 {@code /api/v1}，Controller 内只声明相对路径（如 {@code /health}），
 *       避免与前缀重复拼接。</li>
 *   <li>MyBatis 的 {@code @MapperScan} 占位在 TASK-007 接入依赖后补充；
 *       当前未引入 mybatis-spring-boot-starter，故此处暂不声明该注解。</li>
 * </ul>
 */
@SpringBootApplication
public class InterviewCopilotApplication {

    public static void main(String[] args) {
        SpringApplication.run(InterviewCopilotApplication.class, args);
    }
}
