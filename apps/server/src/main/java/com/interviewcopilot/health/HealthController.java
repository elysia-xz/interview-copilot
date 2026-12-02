package com.interviewcopilot.health;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 健康检查端点。
 *
 * <p>对外路径为 {@code GET /api/v1/health}（前缀由 {@code server.servlet.context-path} 提供，
 * 本类只声明 {@code /health}）。
 *
 * <p>响应字段（TASK-005 约定）：{@code status}、{@code version}、{@code db}、{@code startedAt}。
 * <ul>
 *   <li>{@code db}：数据库尚未接入（TASK-007），当前恒为 {@code DOWN}；TASK-007 完成后必须为
 *       {@code UP}。</li>
 *   <li>响应体暂为扁平对象；TASK-006 引入统一响应信封
 *       {@code {success,data,traceId}} 后改为包裹形式（见 docs/API.md §5.1 目标契约）。</li>
 * </ul>
 */
@RestController
public class HealthController {

    /** 与基线/API.md 一致：ISO-8601 UTC，毫秒精度，形如 2026-12-02T01:02:03.456Z。 */
    private static final DateTimeFormatter ISO_UTC_MILLIS =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC);

    private final String version;
    private final String startedAt;
    private final String dbStatus;

    public HealthController(
            @Value("${app.version:0.1.0}") String version,
            @Value("${app.db-status:DOWN}") String dbStatus) {
        this.version = version;
        this.dbStatus = dbStatus;
        // 记录 Bean 初始化时刻作为进程启动时间（上下文刷新期，足够代表启动时刻）
        this.startedAt = ISO_UTC_MILLIS.format(Instant.now(Clock.systemUTC()));
    }

    @GetMapping("/health")
    public HealthResponse health() {
        return new HealthResponse("UP", version, dbStatus, startedAt);
    }

    /** 健康检查响应体。 */
    public record HealthResponse(String status, String version, String db, String startedAt) {
    }
}
