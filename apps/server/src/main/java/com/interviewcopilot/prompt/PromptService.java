package com.interviewcopilot.prompt;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewcopilot.prompt.dto.PromptTemplateResponse;
import com.interviewcopilot.prompt.entity.PromptTemplate;
import com.interviewcopilot.prompt.repository.PromptTemplateMapper;

/**
 * 提示词模板服务（TASK-024，API.md §5.5）。
 *
 * <p>V0.1 **只读**：3 条内置模板由 Flyway V2 种子写入，本服务不提供增删改
 * （自定义模板管理不在 V0.1 范围）。
 *
 * <p>{@code variables} 在数据库中为 JSON 数组文本，读取时解析为字符串数组；
 * 解析失败按空数组处理并记录 WARN（不因脏数据让整个接口 500）。
 */
@Service
public class PromptService {

    private static final Logger log = LoggerFactory.getLogger(PromptService.class);
    /** 默认模板 code（基线 §6.2 种子）。 */
    public static final String DEFAULT_CODE = "QA_DEFAULT";

    private final PromptTemplateMapper mapper;
    private final ObjectMapper objectMapper;

    public PromptService(PromptTemplateMapper mapper, ObjectMapper objectMapper) {
        this.mapper = mapper;
        this.objectMapper = objectMapper;
    }

    /** 全部模板（内置 + 自定义），按 id 升序。 */
    public List<PromptTemplateResponse> list() {
        return mapper.listAll().stream().map(this::toResponse).toList();
    }

    /** 按 code 查模板；不存在返回 {@code null}。 */
    public PromptTemplateResponse findByCode(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        PromptTemplate entity = mapper.findByCode(code);
        return entity == null ? null : toResponse(entity);
    }

    /** 默认模板 {@code QA_DEFAULT}；理论上必定存在（V2 种子）。 */
    public PromptTemplateResponse defaultTemplate() {
        return findByCode(DEFAULT_CODE);
    }

    private PromptTemplateResponse toResponse(PromptTemplate entity) {
        return new PromptTemplateResponse(
                entity.getId(),
                entity.getCode(),
                entity.getName(),
                entity.getScene(),
                entity.getContent(),
                parseVariables(entity.getVariables()),
                entity.getIsBuiltin() != null && entity.getIsBuiltin() == 1,
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }

    private List<String> parseVariables(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<String>>() { });
        } catch (Exception error) {
            log.warn("prompt_template.variables is not valid json; treated as empty");
            return new ArrayList<>();
        }
    }
}
