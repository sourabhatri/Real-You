import fs from 'node:fs';
import path from 'node:path';
import { defineConfig } from 'vite';

function injectSwPrecacheAssets() {
  return {
    name: 'inject-sw-precache-assets',
    apply: 'build',
    writeBundle(options, bundle) {
      const outDir = options.dir || path.resolve(process.cwd(), 'dist');
      const swPath = path.join(outDir, 'sw.js');
      if (!fs.existsSync(swPath)) return;

      const assetFiles = Object.keys(bundle)
        .filter((fileName) => !fileName.endsWith('.map') && fileName !== 'index.html')
        .map((fileName) => `./${fileName.replace(/\\/g, '/')}`);

      const swSource = fs.readFileSync(swPath, 'utf8');
      const serialized = assetFiles.map((f) => `  '${f}',`).join('\n');
      const updated = swSource.replace(
        '/*__VITE_PRECACHE_ASSETS__*/',
        serialized
      );
      fs.writeFileSync(swPath, updated, 'utf8');
    }
  };
}

export default defineConfig({
  base: './',
  plugins: [injectSwPrecacheAssets()],
  build: {
    outDir: 'dist',
    emptyOutDir: true,
    assetsDir: 'assets',
    cssCodeSplit: false,
  },
  server: {
    host: '127.0.0.1',
    port: 5173,
    strictPort: false,
  },
  preview: {
    host: '127.0.0.1',
    port: 4173,
    strictPort: false,
  },
});
