import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

// 모바일 앱 화면 개발 서버 (http://127.0.0.1:5175). /api 는 모바일 앱 서버(8083)로 넘긴다.
// 쿠키를 쓰지 않고 토큰을 헤더로 보내므로 출처가 달라도 되지만, 운영 nginx 와 같은 경로 규칙으로 맞춘다.
export default defineConfig({
  plugins: [react()],
  server: {
    host: '127.0.0.1',
    port: 5175,
    strictPort: true,
    proxy: {
      '/api': { target: process.env.MOBILE_URL ?? 'http://127.0.0.1:8083', changeOrigin: false },
    },
  },
});
