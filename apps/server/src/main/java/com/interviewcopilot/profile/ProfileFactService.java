package com.interviewcopilot.profile;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;

/**
 * 个人事实的确认、修正与删除（TASK-068）。
 *
 * <p>核心不变量（ADR-022 L1）：
 * <ul>
 *   <li>只有用户操作才能产生 `CONFIRMED` / `USER_CONFIRMED`；</li>
 *   <li>用户修正 = 旧条目标记 `DELETED`（保留审计）+ 写入新的 `USER_CONFIRMED` 条目；
 *       旧条目**立即失效**（检索 SQL 排除，FTS 触发器同步删除索引行）；</li>
 *   <li>任何一条事实的变更都写 `project_fact_source` 留痕，便于回溯。</li>
 * </ul>
 */
@Service
public class ProfileFactService {

    /** 允许的确认状态（用户可设置）。 */
    private static final List<String> USER_SETTABLE = List.of("CONFIRMED", "REJECTED");

    private final ProfileFactMapper mapper;

    public ProfileFactService(ProfileFactMapper mapper) {
        this.mapper = mapper;
    }

    /** 列表（含来源与状态），可按状态过滤。 */
    public List<ProfileFactMapper.FactRow> list(long resumeId, String status) {
        if (mapper.countResume(resumeId) == 0) {
            throw new BusinessException(ErrorCode.PROFILE_RESUME_NOT_FOUND, "简历不存在或已被删除");
        }
        String filter = status == null || status.isBlank() ? null : status.toUpperCase();
        return filter == null
                ? mapper.listByResume(resumeId)
                : mapper.listByResumeAndStatus(resumeId, filter);
    }

    /** 确认或拒绝一条事实。 */
    @Transactional
    public ProfileFactMapper.FactRow setStatus(long factId, String status) {
        String target = status == null ? "" : status.toUpperCase();
        if (!USER_SETTABLE.contains(target)) {
            throw new BusinessException(ErrorCode.COMMON_VALIDATION_FAILED,
                    "状态只能是 CONFIRMED 或 REJECTED");
        }
        ProfileFactMapper.FactRow row = requireFact(factId);
        mapper.updateStatus(factId, target, "USER_CONFIRMED");
        mapper.insertSource(factId, "USER_EDIT", "user:confirm", "用户将状态设为 " + target);
        return mapper.findById(factId);
    }

    /**
     * 修正事实内容。
     *
     * <p>旧条目置 `DELETED`（不再参与检索与引用），新条目以 `USER_CONFIRMED` 写入，
     * 并保留"用户修正"来源记录。
     */
    @Transactional
    public ProfileFactMapper.FactRow updateContent(long factId, String content, String category) {
        ProfileFactMapper.FactRow old = requireFact(factId);
        String text = content == null ? "" : content.trim();
        if (text.isEmpty()) {
            throw new BusinessException(ErrorCode.COMMON_VALIDATION_FAILED, "事实内容不能为空");
        }
        if (text.length() > 500) {
            throw new BusinessException(ErrorCode.COMMON_VALIDATION_FAILED, "事实内容不能超过 500 字");
        }
        String newCategory = category == null || category.isBlank()
                ? old.category()
                : category.toUpperCase();
        if (!ResumeParsePayloadValidator.CATEGORIES.contains(newCategory)) {
            throw new BusinessException(ErrorCode.COMMON_VALIDATION_FAILED, "事实类别非法");
        }

        mapper.updateStatus(factId, "DELETED", old.sourceType());
        mapper.insertSource(factId, "USER_EDIT", "user:edit",
                "用户修正：" + (old.content().length() > 60 ? old.content().substring(0, 60) + "…" : old.content()));

        long newId = mapper.insertUserFact(old.resumeId(), old.projectId(), newCategory, text);
        mapper.insertSource(newId, "USER_INPUT", "user:edit", "用户修正后的事实");
        return mapper.findById(newId);
    }

    /** 删除事实（物理删除，索引由触发器同步清理）。 */
    @Transactional
    public void delete(long factId) {
        ProfileFactMapper.FactRow row = requireFact(factId);
        mapper.insertSource(factId, "USER_EDIT", "user:delete", "用户删除该事实");
        mapper.deleteById(factId);
        // 触发一次读取失败以确保调用方知道已删除
        if (mapper.findById(factId) != null) {
            throw new BusinessException(ErrorCode.COMMON_INTERNAL_ERROR, "删除失败，请重试");
        }
    }

    /** 来源链（审计）。 */
    public List<String> sources(long factId) {
        requireFact(factId);
        return mapper.listSourceLines(factId);
    }

    private ProfileFactMapper.FactRow requireFact(long factId) {
        ProfileFactMapper.FactRow row = mapper.findById(factId);
        if (row == null) {
            throw new BusinessException(ErrorCode.COMMON_NOT_FOUND, "该事实不存在或已被删除");
        }
        return row;
    }
}
