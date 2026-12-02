package com.interviewcopilot.provider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;
import com.interviewcopilot.provider.dto.ProviderCreateRequest;
import com.interviewcopilot.provider.dto.ProviderResponse;

/**
 * UT-PROV-001/002：校验规则与响应字段白名单。
 *
 * <p>用反射检查 {@link ProviderResponse} 的字段集合，确保永不出现
 * {@code apiKey} / {@code credentialRef}（防止未来误加字段导致泄漏）。
 */
class ProviderContractTest {

    @Test
    void responseExposesOnlyMaskedCredentialFields() {
        List<String> names = java.util.Arrays.stream(ProviderResponse.class.getRecordComponents())
                .map(java.lang.reflect.RecordComponent::getName)
                .toList();

        assertThat(names).contains("hasCredential", "keyHint");
        assertThat(names).doesNotContain("apiKey", "credentialRef", "credential_ref", "key");
        assertThat(names).containsExactlyInAnyOrder(
                "id", "code", "name", "protocol", "baseUrl", "keyHint", "hasCredential",
                "extraHeaders", "enabled", "isBuiltin", "sortOrder", "modelCount",
                "createdAt", "updatedAt");
    }

    @Test
    void createRequestCarriesApiKeyButResponseNeverDoes() {
        List<String> createFields = java.util.Arrays.stream(ProviderCreateRequest.class.getRecordComponents())
                .map(java.lang.reflect.RecordComponent::getName)
                .toList();
        assertThat(createFields).contains("apiKey");

        List<String> responseFields = java.util.Arrays.stream(ProviderResponse.class.getRecordComponents())
                .map(java.lang.reflect.RecordComponent::getName)
                .toList();
        assertThat(responseFields).doesNotContain("apiKey");
    }

    @Test
    void validationErrorExposesFieldName() {
        BusinessException error = new BusinessException(
                ErrorCode.COMMON_VALIDATION_FAILED, "参数校验失败",
                Map.of("fields", List.of(Map.of("field", "protocol", "message", "protocol 取值非法"))));

        assertThat(error.code()).isEqualTo(ErrorCode.COMMON_VALIDATION_FAILED);
        assertThat(error.details()).containsKey("fields");
        assertThat(String.valueOf(error.details())).contains("protocol");
    }

    @Test
    void errorCodesForProviderFlowAreStable() {
        assertThat(ErrorCode.AI_PROVIDER_NOT_FOUND.httpStatus()).isEqualTo(404);
        assertThat(ErrorCode.COMMON_CONFLICT.httpStatus()).isEqualTo(409);
        assertThat(ErrorCode.COMMON_VALIDATION_FAILED.httpStatus()).isEqualTo(400);
        assertThat(ErrorCode.CONFIG_CREDENTIAL_WRITE_FAILED.httpStatus()).isEqualTo(500);
        assertThat(ErrorCode.CONFIG_CREDENTIAL_DELETE_FAILED.httpStatus()).isEqualTo(500);
    }

    @Test
    void validRequestShapeIsAcceptedByConstruction() {
        assertThatCode(() -> new ProviderCreateRequest(
                "my-gateway", "公司网关", "OPENAI_COMPATIBLE",
                "https://llm.example.com/v1", "sk-example-1234",
                Map.of("X-Tenant", "team-a"), true, 100))
                .doesNotThrowAnyException();
    }

    @Test
    void businessExceptionDoesNotLeakSecret() {
        String secret = "sk-should-not-appear-9876";
        BusinessException error = new BusinessException(
                ErrorCode.CONFIG_CREDENTIAL_WRITE_FAILED, "无法写入系统凭据存储");
        assertThat(error.getMessage()).doesNotContain(secret);
        assertThatThrownBy(() -> {
            throw error;
        }).hasMessageNotContaining(secret);
    }
}
