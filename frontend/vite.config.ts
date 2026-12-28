import { existsSync, unlinkSync } from 'node:fs';
import tailwind from '@tailwindcss/vite';
import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

const target = process.env.VITE_API_BASE_URL || 'http://127.0.0.1:8181';
export default defineConfig({
  plugins: [react(), tailwind(), {
    name: 'local-shutdown',
    configureServer(server) {
      const dir = process.env.LOCAL_SHUTDOWN_DIR;
      if (!dir) return;
      const file = dir + '/frontend-' + process.pid + '.stop';
      const timer = setInterval(() => {
        if (!existsSync(file)) return;
        clearInterval(timer);
        unlinkSync(file);
        void server.close();
      }, 750);
      server.httpServer?.once('close', () => clearInterval(timer));
    }
  }],
  server: {
    host: '127.0.0.1',
    port: 5181,
    strictPort: true,
    proxy: { '/api': target, '/actuator': target, '/v3': target }
  }
});
