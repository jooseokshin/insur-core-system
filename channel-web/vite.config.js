import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

// 고객 화면 개발 서버 (http://127.0.0.1:5174). /api 와 /mcp 는 채널계(8082)로 넘긴다.
// 운영 이미지의 nginx 와 같은 경로 규칙이라 브라우저는 한 출처만 보고, 세션 쿠키·CSRF 쿠키가 그대로 동작한다.
export default defineConfig({
  plugins: [react()],
  server: {
    host: '127.0.0.1',
    port: 5174,
    strictPort: true,
    proxy: {
      '/api': { target: process.env.CHANNEL_URL ?? 'http://127.0.0.1:8082', changeOrigin: false },
      '/mcp': { target: process.env.CHANNEL_URL ?? 'http://127.0.0.1:8082', changeOrigin: false },
    },
  },
});
