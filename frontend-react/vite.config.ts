import fs from 'node:fs';
import http from 'node:http';
import path from 'node:path';
import { defineConfig, type Plugin } from 'vite';
import react from '@vitejs/plugin-react';

function appendProxyLog(line: string) {
  try {
    const gamesDir = path.resolve(process.cwd(), '..', 'games');
    fs.mkdirSync(gamesDir, { recursive: true });
    const logPath = path.join(gamesDir, 'vite-proxy-errors.log');
    fs.appendFileSync(logPath, `${new Date().toISOString()} ${line}\n`, 'utf8');
  } catch (err) {
    console.error('[Vite Proxy Logger] Failed to write proxy log:', err);
  }
}

function configureKeepAlivePlugin(): Plugin {
  return {
    name: 'backgammon-keep-alive',
    configureServer(server) {
      const httpServer = server.httpServer;
      if (!httpServer) {
        return;
      }
      if ('keepAliveTimeout' in httpServer) {
        httpServer.keepAliveTimeout = 120_000;
        httpServer.headersTimeout = 125_000;
      }
      httpServer.on('clientError', (err) => {
        const code = (err as NodeJS.ErrnoException).code ?? 'UNKNOWN';
        const line = `[CLIENT_SOCKET_ERROR] code=${code} message="${err.message}"`;
        console.warn(line);
        appendProxyLog(`${line}\n${err.stack ?? ''}`);
      });
    },
  };
}

export default defineConfig({
  plugins: [react(), configureKeepAlivePlugin()],
  server: {
    port: 5173,
    proxy: {
      '/api/auth': {
        target: 'http://127.0.0.1:8081',
        changeOrigin: true,
        timeout: 30000,
        proxyTimeout: 30000,
        configure(proxy) {
          proxy.on('error', (err, req) => {
            const code = (err as NodeJS.ErrnoException).code ?? 'UNKNOWN';
            const line = `[AUTH_PROXY_ERROR] ${req.method ?? '?'} ${req.url ?? '?'} code=${code} message="${err.message}"`;
            console.error(line, err);
            appendProxyLog(`${line}\n${err.stack ?? ''}`);
          });
        },
      },
      '/api': {
        target: 'http://127.0.0.1:8080',
        changeOrigin: true,
        timeout: 120000,
        proxyTimeout: 120000,
        agent: new http.Agent({
          keepAlive: true,
          keepAliveMsecs: 30_000,
          maxSockets: 20,
          maxFreeSockets: 10,
        }),
        configure(proxy) {
          proxy.on('error', (err, req) => {
            const code = (err as NodeJS.ErrnoException).code ?? 'UNKNOWN';
            const line = `[PROXY_ERROR] ${req.method ?? '?'} ${req.url ?? '?'} code=${code} message="${err.message}"`;
            console.error(line, err);
            appendProxyLog(`${line}\n${err.stack ?? ''}`);
          });
          proxy.on('proxyRes', (proxyRes, req) => {
            const status = proxyRes.statusCode ?? 0;
            if (status >= 400) {
              const line = `[PROXY_RES] ${req.method ?? '?'} ${req.url ?? '?'} status=${status}`;
              console.warn(line);
              if (status >= 500) {
                appendProxyLog(line);
              }
            }
          });
        },
      },
    },
  },
});
