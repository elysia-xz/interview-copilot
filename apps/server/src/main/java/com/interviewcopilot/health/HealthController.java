package com.interviewcopilot.health;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.interviewcopilot.common.api.ApiResponse;

/**
 * 健康检查端点。
 *
 * <p>对外路径为 {@code GET /api/v1/health}（前缀由 {@code server.servlet.context-path} 提供，
 * 本类只声明 {@code /health}）。该端点是**唯一公开**端点，不需要 {@code X-ICP-Token}。
 *
 * <p>响应体遵循统一信封 {@code {success,data,traceId}}（TASK-006 起）。
 * {@code data.db} 在 TASK-007 前固定为 {@code DOWN}，接入数据源后为 {@code UP}。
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
        this.startedAt = ISO_UTC_MILLIS.format(Instant.now(Clock.systemUTC()));
    }

    @GetMapping("/health")
    public ApiResponse<HealthResponse> health() {
        return ApiResponse.ok(new HealthResponse("UP", version, dbStatus, startedAt));
    }

    /** 健康检查响应体。 */
    public record HealthResponse(String status, String version, String db, String startedAt) {
    }
}
