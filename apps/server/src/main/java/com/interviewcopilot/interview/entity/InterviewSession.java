package com.interviewcopilot.interview.entity;

/**
 * 表 {@code interview_session} 的实体（V3 建表 + V7 追加角色/留存列，TASK-081）。
 *
 * <p>可变 POJO：MyBatis 依赖 setter 映射，插入后回填主键。
 */
public class InterviewSession {

    private Long id;
    private Long sessionId;
    private Long resumeId;
    private Long jobId;
    private String mode;
    private String answerMode;
    private String difficulty;
    private Integer plannedTurns;
    private String status;
    private String startedAt;
    private String endedAt;
    private String userRole;
    private String aiPersona;
    private String transcriptRetention;
    private Integer voiceEnabled;
    private Long sttProviderId;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getSessionId() {
        return sessionId;
    }

    public void setSessionId(Long sessionId) {
        this.sessionId = sessionId;
    }

    public Long getResumeId() {
        return resumeId;
    }

    public void setResumeId(Long resumeId) {
        this.resumeId = resumeId;
    }

    public Long getJobId() {
        return jobId;
    }

    public void setJobId(Long jobId) {
        this.jobId = jobId;
    }

    public String getMode() {
        return mode;
    }

    public void setMode(String mode) {
        this.mode = mode;
    }

    public String getAnswerMode() {
        return answerMode;
    }

    public void setAnswerMode(String answerMode) {
        this.answerMode = answerMode;
    }

    public String getDifficulty() {
        return difficulty;
    }

    public void setDifficulty(String difficulty) {
        this.difficulty = difficulty;
    }

    public Integer getPlannedTurns() {
        return plannedTurns;
    }

    public void setPlannedTurns(Integer plannedTurns) {
        this.plannedTurns = plannedTurns;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getStartedAt() {
        return startedAt;
    }

    public void setStartedAt(String startedAt) {
        this.startedAt = startedAt;
    }

    public String getEndedAt() {
        return endedAt;
    }

    public void setEndedAt(String endedAt) {
        this.endedAt = endedAt;
    }

    public String getUserRole() {
        return userRole;
    }

    public void setUserRole(String userRole) {
        this.userRole = userRole;
    }

    public String getAiPersona() {
        return aiPersona;
    }

    public void setAiPersona(String aiPersona) {
        this.aiPersona = aiPersona;
    }

    public String getTranscriptRetention() {
        return transcriptRetention;
    }

    public void setTranscriptRetention(String transcriptRetention) {
        this.transcriptRetention = transcriptRetention;
    }

    public Integer getVoiceEnabled() {
        return voiceEnabled;
    }

    public void setVoiceEnabled(Integer voiceEnabled) {
        this.voiceEnabled = voiceEnabled;
    }

    public Long getSttProviderId() {
        return sttProviderId;
    }

    public void setSttProviderId(Long sttProviderId) {
        this.sttProviderId = sttProviderId;
    }
}
