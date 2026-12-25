-- V10：TASK-088 评价附带 user_role 快照（ADR-024：任何导出/评价/报告必须携带 user_role，否则语义会颠倒）
-- 只增可空列，不修改 V3 既有数据。

ALTER TABLE interview_evaluation ADD COLUMN user_role TEXT
    CHECK (user_role IS NULL OR user_role IN ('CANDIDATE','INTERVIEWER'));
