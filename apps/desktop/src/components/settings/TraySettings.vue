<script setup lang="ts">
import { useSettingsStore } from '../../stores/settings'

/**
 * 托盘与隐私设置（TASK-050）。
 *
 * 托盘开关：`tray.enabled` 由主进程在**启动时**读取，因此修改后需重启生效；
 * 界面明确提示，避免用户以为"关了就立刻消失"。
 */
const settings = useSettingsStore()

const trayEnabled = computed({
  get: () => settings.getBoolean('tray.enabled'),
  set: (value: boolean) => settings.set('tray.enabled', String(value)),
})

const logPromptContent = computed({
  get: () => settings.getBoolean('privacy.logPromptContent'),
  set: (value: boolean) => settings.set('privacy.logPromptContent', String(value)),
})
</script>

<template>
  <section class="tray-settings">
    <div class="settings-row">
      <label class="settings-row__label">启用系统托盘</label>
      <el-switch v-model="trayEnabled" />
      <span class="settings-row__hint">关闭后不再显示托盘图标；需重启应用生效</span>
    </div>

    <div class="settings-row settings-row--stack">
      <label class="settings-row__label">在日志中记录提示词内容</label>
      <el-switch v-model="logPromptContent" />
      <p class="settings-row__warning">
        默认关闭。开启后日志可能包含你的提问与上下文，**可能泄露面试题目或个人信息**；
        仅在排查问题时临时开启。回答内容与 API Key 始终不会写入日志。
      </p>
    </div>
  </section>
</template>

<style scoped>
.tray-settings {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
</style>
