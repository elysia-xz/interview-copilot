package com.interviewcopilot.prompt.dto;

/**
 * 提示词模板响应（API.md §5.5）。
 *
 * @param variables 模板声明的变量名数组（DB 中为 TEXT，透出为数组）
 */
public record PromptTemplateResponse(
        long id,
        String code,
        String name,
        String scene,
        String content,
        java.util.List<String> variables,
        boolean isBuiltin,
        String createdAt,
        String updatedAt) {
}
