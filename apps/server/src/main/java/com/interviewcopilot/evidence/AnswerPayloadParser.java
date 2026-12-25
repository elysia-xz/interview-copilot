package com.interviewcopilot.evidence;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.springframework.stereotype.Component;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 结构化回答解析（TASK-078）。
 *
 * <p>模型输出必须是 JSON 对象（允许 ```json 围栏和前后解说，会被剥离）。
 * 字段不合法时抛出 {@link InvalidAnswerPayloadException}，调用方可以把本次回答降级为
 * 纯文本并按 GENERAL_KNOWLEDGE/UNSUPPORTED 处理，而不是放行未经校验的个人经历。
 */
@Component
public class AnswerPayloadParser {

    private final ObjectMapper objectMapper;

    public AnswerPayloadParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /** 结构化回答解析失败（不含模型原文，避免日志/接口泄露）。 */
    public static final class InvalidAnswerPayloadException extends RuntimeException {
        private final String reason;

        InvalidAnswerPayloadException(String reason) {
            super(reason);
            this.reason = reason;
        }

        public String reason() {
            return reason;
        }
    }

    public AnswerPayload parse(String raw) {
        String json = extractJson(raw);
        JsonNode root;
        try {
            root = objectMapper.readTree(json);
        } catch (JsonProcessingException error) {
            throw new InvalidAnswerPayloadException("模型返回内容不是合法 JSON");
        }
        if (root == null || !root.isObject()) {
            throw new InvalidAnswerPayloadException("模型返回内容不是 JSON 对象");
        }

        String answerMarkdown = stringField(root, "answerMarkdown", "");
        List<Long> usedFactIds = longList(root, "usedFactIds");
        List<AnswerClaim> claims = claims(root);
        List<String> gaps = stringList(root, "gaps");
        List<String> followUps = stringList(root, "followUps");
        return new AnswerPayload(answerMarkdown, usedFactIds, claims, gaps, followUps);
    }

    private List<AnswerClaim> claims(JsonNode root) {
        JsonNode node = root.get("claims");
        if (node == null || node.isNull()) {
            return List.of();
        }
        if (!node.isArray()) {
            throw new InvalidAnswerPayloadException("claims 必须是数组");
        }
        List<AnswerClaim> claims = new ArrayList<>();
        for (JsonNode item : node) {
            if (!item.isObject()) {
                throw new InvalidAnswerPayloadException("claims 的元素必须是对象");
            }
            String text = stringField(item, "text", "");
            if (text.isBlank()) {
                throw new InvalidAnswerPayloadException("claim 缺少 text");
            }
            String kindValue = stringField(item, "kind", "").toUpperCase(Locale.ROOT);
            ClaimKind kind;
            if ("PROJECT".equals(kindValue)) {
                kind = ClaimKind.PROJECT;
            } else if ("GENERAL".equals(kindValue)) {
                kind = ClaimKind.GENERAL;
            } else {
                throw new InvalidAnswerPayloadException("claim kind 非法：" + kindValue);
            }
            Long factId = null;
            JsonNode factNode = item.get("factId");
            if (factNode != null && !factNode.isNull()) {
                if (!factNode.isIntegralNumber()) {
                    throw new InvalidAnswerPayloadException("claim factId 必须是整数或 null");
                }
                factId = factNode.longValue();
            }
            claims.add(new AnswerClaim(text.trim(), factId, kind));
            if (claims.size() > 200) {
                throw new InvalidAnswerPayloadException("claims 条数超出上限");
            }
        }
        return claims;
    }

    private static String stringField(JsonNode node, String field, String fallback) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return fallback;
        }
        if (!value.isTextual()) {
            throw new InvalidAnswerPayloadException(field + " 必须是字符串或 null");
        }
        return value.asText();
    }

    private static List<Long> longList(JsonNode root, String field) {
        JsonNode node = root.get(field);
        if (node == null || node.isNull()) {
            return List.of();
        }
        if (!node.isArray()) {
            throw new InvalidAnswerPayloadException(field + " 必须是数组");
        }
        List<Long> ids = new ArrayList<>();
        for (JsonNode item : node) {
            if (!item.isIntegralNumber()) {
                throw new InvalidAnswerPayloadException(field + " 的元素必须是整数");
            }
            ids.add(item.longValue());
        }
        return ids;
    }

    private static List<String> stringList(JsonNode root, String field) {
        JsonNode node = root.get(field);
        if (node == null || node.isNull()) {
            return List.of();
        }
        if (!node.isArray()) {
            throw new InvalidAnswerPayloadException(field + " 必须是数组");
        }
        List<String> values = new ArrayList<>();
        for (JsonNode item : node) {
            if (!item.isTextual()) {
                throw new InvalidAnswerPayloadException(field + " 的元素必须是字符串");
            }
            String value = item.asText().trim();
            if (!value.isEmpty()) {
                values.add(value);
            }
        }
        return values;
    }

    /** 从模型输出提取 JSON 对象（容忍 ```json 围栏与前后解说）。 */
    static String extractJson(String answer) {
        String text = answer == null ? "" : answer.trim();
        int fence = text.indexOf("```");
        if (fence >= 0) {
            int start = text.indexOf('\n', fence);
            int end = text.indexOf("```", start + 1);
            if (start > 0 && end > start) {
                text = text.substring(start + 1, end).trim();
                if (text.startsWith("json")) {
                    text = text.substring(4).trim();
                }
            }
        }
        int first = text.indexOf('{');
        int last = text.lastIndexOf('}');
        if (first >= 0 && last > first) {
            text = text.substring(first, last + 1);
        }
        return text;
    }
}
