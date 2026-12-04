import { test } from '@playwright/test'
import { _electron as electron } from '@playwright/test'
import { join } from 'node:path'
const INSTALL_DIR = join(process.env.LOCALAPPDATA ?? '', 'Programs', 'Interview Copilot')
test('store key', async () => {
  test.setTimeout(180_000)
  const env: NodeJS.ProcessEnv = { ...process.env }
  delete env.ELECTRON_RUN_AS_NODE
  delete env.ICP_DATA_DIR
  const app = await electron.launch({ executablePath: join(INSTALL_DIR, 'Interview Copilot.exe'), env })
  const findMain = async () => {
    const t0 = Date.now()
    while (Date.now() - t0 < 60_000) {
      for (const w of app.windows()) if (!w.isClosed() && w.url() && !w.url().includes('splash.html')) return w
      await new Promise((r) => setTimeout(r, 200))
    }
    throw new Error('no main window')
  }
  const page = await findMain()
  await page.waitForSelector('.titlebar', { timeout: 60_000 })
  const ep = await page.evaluate(async () => (globalThis as unknown as {
    icp: { backend: { getEndpoint: () => Promise<{ apiBase: string; token: string }> } }
  }).icp.backend.getEndpoint())
  for (let i = 0; i < 200; i++) { try { if ((await fetch(`${ep.apiBase}/health`)).ok) break } catch {} await new Promise((r) => setTimeout(r, 300)) }
  const h = { 'Content-Type': 'application/json', 'X-ICP-Token': ep.token }
  const list = (await (await fetch(`${ep.apiBase}/providers`, { headers: h })).json()) as { data: { items: Array<{ id: number; code: string }> } }
  const t = list.data.items.find((x) => x.code === 'xingshi-litellm')
  const res = await fetch(`${ep.apiBase}/providers/${t!.id}`, { method: 'PUT', headers: h, body: JSON.stringify({ baseUrl: process.env.ICP_REAL_BASE_URL, apiKey: process.env.ICP_REAL_API_KEY, enabled: true }) })
  const b = (await res.json()) as { data?: { hasCredential?: boolean } }
  console.log('STORE>>>', res.status, b.data?.hasCredential)
  await app.close()
})