package com.interviewcopilot.health;

import java.util.Map;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.interviewcopilot.common.api.ApiResponse;
import com.interviewcopilot.evidence.FtsSupport;

/**
 * 健康检查端点。
 *
 * <p>对外路径为 {@code GET /api/v1/health}（前缀由 {@code server.servlet.context-path} 提供，
 * 本类只声明 {@code /health}）。该端点是**唯一公开**端点，不需要 {@code X-ICP-Token}。
 *
 * <p>{@code data.db} 通过执行 {@code SELECT 1} 探测（TASK-007 起）：成功为 {@code UP}，
 * 任何异常为 {@code DOWN}，且**始终返回 HTTP 200**（不因数据库故障返回 5xx，见 API.md §5.1）。
 */
@RestController
public class HealthController {

    /** 与基线/API.md 一致：ISO-8601 UTC，毫秒精度，形如 2026-12-02T01:02:03.456Z。 */
    private static final DateTimeFormatter ISO_UTC_MILLIS =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC);

    private static final Logger log = LoggerFactory.getLogger(HealthController.class);

    private final JdbcTemplate jdbcTemplate;
    private final FtsSupport ftsSupport;
    private final String version;
    private final String startedAt;

    public HealthController(
            JdbcTemplate jdbcTemplate,
            FtsSupport ftsSupport,
            @org.springframework.beans.factory.annotation.Value("${app.version:0.1.0}") String version) {
        this.jdbcTemplate = jdbcTemplate;
        this.ftsSupport = ftsSupport;
        this.version = version;
        this.startedAt = ISO_UTC_MILLIS.format(Instant.now(Clock.systemUTC()));
    }

    @GetMapping("/health")
    public ApiResponse<HealthResponse> health() {
        // TASK-065：把存储能力暴露出来，便于在任何环境（含打包版）确证 FTS5 是否可用
        return ApiResponse.ok(new HealthResponse(
                "UP", version, probeDatabase(), startedAt, Map.of("fts5", ftsSupport.probe())));
    }

    private String probeDatabase() {
        try {
            Integer one = jdbcTemplate.queryForObject("SELECT 1", Integer.class);
            return (one != null && one == 1) ? "UP" : "DOWN";
        } catch (RuntimeException ex) {
            // 只记类型与简短原因，避免把连接串/路径写进日志
            log.warn("health db probe failed: {}", ex.getClass().getSimpleName());
            return "DOWN";
        }
    }

    /** 健康检查响应体。 */
    public record HealthResponse(
            String status, String version, String db, String startedAt, Map<String, Boolean> features) {
    }
}
