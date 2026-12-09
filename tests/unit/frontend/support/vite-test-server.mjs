import { fileURLToPath } from 'node:url';
import { createServer } from '../../../../serwio-frontend/node_modules/vite/dist/node/index.js';

export function createViteTestServer() {
  return createServer({
    root: fileURLToPath(new URL('../../../../serwio-frontend', import.meta.url)),
    configFile: false,
    envFile: false,
    // Równoległe testy SSR nie potrzebują wspólnego cache zależności przeglądarki.
    optimizeDeps: { noDiscovery: true, include: [] },
    server: { middlewareMode: true, watch: null, ws: false },
  });
}
