package com.interviewcopilot;

import org.apache.ibatis.annotations.Mapper;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

import com.interviewcopilot.common.runtime.ParentProcessWatchdog;

/**
 * Interview Copilot 本地后端服务启动类。
 *
 * <p>说明：
 * <ul>
 *   <li>仅监听 127.0.0.1，端口来自 {@code ICP_PORT}（默认 18765），见 {@code application.yml}。</li>
 *   <li>上下文路径统一为 {@code /api/v1}，Controller 内只声明相对路径（如 {@code /health}），
 *       避免与前缀重复拼接。</li>
 *   <li>{@code @ConfigurationPropertiesScan} 启用 {@code AppProperties} 等配置绑定。</li>
 *   <li>{@code @MapperScan} 仅注册带 {@code @Mapper} 注解的接口（TASK-007 引入，TASK-015 收紧）：
 *       早期只按包扫描会把 {@code CredentialService} 等普通接口误当 Mapper，
 *       启动时才报 "Invalid bound statement"。</li>
 * </ul>
 */
@SpringBootApplication
@ConfigurationPropertiesScan
@MapperScan(basePackages = "com.interviewcopilot", annotationClass = Mapper.class)
public class InterviewCopilotApplication {

    public static void main(String[] args) {
        SpringApplication.run(InterviewCopilotApplication.class, args);
        startParentWatchdog();
    }

    /**
     * AUD-06：由 Electron 主进程通过 {@code ICP_PARENT_PID} 启用。Electron 崩溃/被强杀时
     * 子进程不会收到正常 shutdown 请求，这里检测到父进程消失后退出 JVM（触发 Spring shutdown hook），
     * 避免残留旧 java.exe 继续占用端口与 SQLite 句柄。独立运行后端时无此变量，行为不变。
     */
    private static void startParentWatchdog() {
        long parentPid = ParentProcessWatchdog.parseParentPid(
                System.getenv(ParentProcessWatchdog.ENV_PARENT_PID));
        if (parentPid <= 0) {
            return;
        }
        new ParentProcessWatchdog(parentPid, 2_000L,
                pid -> ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false),
                () -> System.exit(0))
                .start();
    }
}
