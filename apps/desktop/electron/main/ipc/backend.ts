import { ipcMain } from 'electron'

import { IPC, type BackendEndpoint } from '@interview-copilot/shared'

import type { BackendManager } from '../backend/backend-client'

/** `icp:backend:*` 通道（TASK-011）。 */
export function registerBackendIpc(manager: BackendManager): void {
  ipcMain.handle(IPC.backendGetEndpoint, (): BackendEndpoint => manager.getEndpoint())
}
