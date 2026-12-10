import { defineConfig } from '@playwright/test'

const port = Number(process.env.STOCKFLOW_E2E_PORT ?? 5173)
if (!Number.isInteger(port) || port < 1024 || port > 65535) throw new RangeError('Invalid browser test port.')
const origin = `https://localhost:${port}`
const evidence=process.env.STOCKFLOW_EVIDENCE_NAME
if(evidence&&!/^task12-phase121[12]-[a-z-]+\.json$/.test(evidence))throw new Error('Invalid local test evidence name.')

export default defineConfig({
  testDir: './e2e',
  workers: 1,
  reporter:evidence?[['list'],['json',{outputFile:'../backend/logs/'+evidence}]]:[['list']],
  use: {
    baseURL: origin,
    channel: 'msedge',
    ignoreHTTPSErrors: true,
    trace: 'off',
    screenshot: 'off',
    video: 'off',
  },
  webServer: {
    command: process.env.STOCKFLOW_PRODUCTION_E2E==='1'?`node node_modules/vite/bin/vite.js preview --host localhost --port ${port}`:`pnpm run dev -- --port ${port}`,
    url: origin,
    ignoreHTTPSErrors: true,
    reuseExistingServer: false,
  },
})
