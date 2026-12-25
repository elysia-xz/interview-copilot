package com.interviewcopilot.matching;

import java.util.List;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;

/**
 * 匹配结果写入器（TASK-074）。
 *
 * <p>单个短事务内按 (resumeId, jobId) **全量替换**：先删除旧结果，再按本次引擎输出逐条插入。
 * 这样"编辑事实/要求后重算"不会残留旧行，也不会出现重复（unique 索引兜底）。
 * 任何写入失败都会回滚，不会出现一半新一半旧的矩阵。
 */
@Component
class MatchResultWriter {

    private final MatchingMatchMapper mapper;
    private final ObjectMapper objectMapper;

    MatchResultWriter(MatchingMatchMapper mapper, ObjectMapper objectMapper) {
        this.mapper = mapper;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public void replace(long resumeId, long jobId, List<MatchingEngine.MatchItem> items) {
        mapper.deleteByPair(resumeId, jobId);
        for (MatchingEngine.MatchItem item : items) {
            mapper.insert(
                    resumeId,
                    jobId,
                    item.requirementId(),
                    item.status(),
                    factIdsJson(item.factIds()),
                    item.evidenceScore(),
                    item.gapQuestion());
        }
    }

    private String factIdsJson(List<Long> factIds) {
        try {
            return objectMapper.writeValueAsString(factIds == null ? List.of() : factIds);
        } catch (JsonProcessingException error) {
            // 仅序列化 List<Long>，正常不可能失败；失败时按内部错误处理，整事务回滚
            throw new BusinessException(ErrorCode.COMMON_INTERNAL_ERROR, "匹配结果保存失败，请重试");
        }
    }
}
