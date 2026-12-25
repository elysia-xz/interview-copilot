import { ref } from 'vue'

/**
 * 全局“正在录音”可见指示（TASK-086 / ADR-026 §2.4）。
 *
 * 标题栏（AppTitleBar）与语音输入组件同时显示“正在录音”（暂停时显示“已暂停录音”）；
 * 该指示不可被任何设置隐藏（产品红线：明确可见、用户可控）。
 */
export const voiceIndicatorVisible = ref(false)

export function setVoiceIndicator(visible: boolean): void {
  voiceIndicatorVisible.value = visible
}
