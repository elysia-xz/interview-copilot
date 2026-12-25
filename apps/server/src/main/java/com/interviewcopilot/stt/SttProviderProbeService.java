package com.interviewcopilot.stt;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;
import com.interviewcopilot.stt.dto.SttProbeResponse;
import com.interviewcopilot.stt.entity.SttProvider;

/**
 * STT 供应商连通性/鉴权测试（TASK-084）。
 *
 * <p>**只做一次 `GET {baseUrl}/models`**：验证 Base URL 可达、API Key 被接受；
 * **不上传音频、不产生转写费用**。结果里的 note 明确写明这一点。
 *
 * <p>错误语义：无凭据 → 409 {@code CONFIG_KEY_UNAVAILABLE}；401/403 →
 * {@code AI_PROVIDER_AUTH_FAILED}（不暴露响应体与 Key）；超时 → {@code AI_PROVIDER_TIMEOUT}；
 * 连接失败 → {@code AI_PROVIDER_CONNECT_FAILED}；其他状态 → {@code AI_PROVIDER_BAD_RESPONSE}。
 */
@Service
public class SttProviderProbeService {

    private static final String NOTE =
            "已通过连通性/鉴权测试（仅 GET /models，未上传音频、未产生转写费用）。"
                    + "注意：本地不保存音频 ≠ 供应商不保存音频，请在使用前核实该供应商的数据政策。";

    private final SttProviderService providerService;
    private final HttpClient client;
    private final long timeoutMs;

    public SttProviderProbeService(
            SttProviderService providerService,
            @Value("${app.stt.probe-timeout-ms:15000}") long timeoutMs) {
        this.providerService = providerService;
        this.timeoutMs = timeoutMs;
        this.client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(Math.min(timeoutMs, 5000)))
                .build();
    }

    public SttProbeResponse probe(long id) {
        SttProvider provider = providerService.require(id);
        if (!providerService.hasCredential(provider.getCode())) {
            throw new BusinessException(ErrorCode.CONFIG_KEY_UNAVAILABLE,
                    "该 STT 供应商尚未配置 API Key，请先填写后再测试");
        }
        String apiKey = providerService.loadApiKey(provider);
        long startedAt = System.nanoTime();
        try {
            URI uri = URI.create(provider.getBaseUrl() + "/models");
            HttpRequest request = HttpRequest.newBuilder(uri)
                    .timeout(Duration.ofMillis(timeoutMs))
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Accept", "application/json")
                    .GET()
                    .build();
            HttpResponse<Void> response = client.send(request, HttpResponse.BodyHandlers.discarding());
            long latencyMs = (System.nanoTime() - startedAt) / 1_000_000;
            int status = response.statusCode();
            if (status >= 200 && status < 300) {
                return new SttProbeResponse(true, latencyMs, NOTE);
            }
            if (status == 401 || status == 403) {
                throw new BusinessException(ErrorCode.AI_PROVIDER_AUTH_FAILED,
                        "STT 供应商鉴权失败（API Key 无效或无权限）");
            }
            throw new BusinessException(ErrorCode.AI_PROVIDER_BAD_RESPONSE,
                    "STT 供应商连通性测试失败（HTTP " + status + "）");
        } catch (HttpTimeoutException timeout) {
            throw new BusinessException(ErrorCode.AI_PROVIDER_TIMEOUT,
                    "STT 供应商连通性测试超时，请检查网络或稍后重试");
        } catch (IOException error) {
            throw new BusinessException(ErrorCode.AI_PROVIDER_CONNECT_FAILED,
                    "无法连接 STT 供应商，请检查网络与 Base URL");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new BusinessException(ErrorCode.AI_PROVIDER_CONNECT_FAILED,
                    "STT 供应商连通性测试被中断");
        } finally {
            apiKey = null;
        }
    }
}
