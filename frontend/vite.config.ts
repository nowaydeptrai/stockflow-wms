import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import basicSsl from '@vitejs/plugin-basic-ssl'

const apiPort = Number(process.env.STOCKFLOW_DEV_API_PORT ?? 8080)
if (!Number.isInteger(apiPort) || apiPort < 1 || apiPort > 65535) throw new Error('Invalid loopback API port.')

export default defineConfig({
  plugins: [react(), basicSsl()],
  server: {
    host: 'localhost',
    port: 5173,
    strictPort: true,
    proxy: {
      '/api': {
        target: `http://127.0.0.1:${apiPort}`,
        configure(proxy) {
          proxy.on('proxyReq', (upstream, request) => {
            // TLS terminates here. Preserve the browser adapter's exact Origin proof.
            const host = request.headers.host ?? request.headers[':authority']
            if (!request.url?.startsWith('/api/v1/auth/browser/') && typeof host === 'string' &&
                request.headers.origin === `https://${host}`) {
              upstream.removeHeader('Origin')
            }
          })
        },
      },
    },
  },
})
