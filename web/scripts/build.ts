import { cp, mkdir, readFile, rm, stat, writeFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { build } from 'esbuild';
import type { BuildOptions } from 'esbuild';
import { apacheFiles, assetLinks, headersFile, readConfig } from '../src/hosting.ts';

const root = fileURLToPath(new URL('..', import.meta.url));
const engineDir = `${root}dist/engine`;
const localDir = `${root}dist/local`;
const siteDir = `${root}dist/site`;

const shared: BuildOptions = {
  absWorkingDir: root,
  bundle: true,
  format: 'esm',
  minify: true,
  target: 'chrome107',
  legalComments: 'linked',
  jsx: 'automatic',
  define: { 'process.env.NODE_ENV': '"production"' },
  logLevel: 'warning',
};

async function sdkVersion(): Promise<string> {
  const manifest = await readFile(`${root}node_modules/@tensorpass/aiconnect/package.json`, 'utf8');
  return (JSON.parse(manifest) as { version: string }).version;
}

async function copyLicences(target: string, packages: string[]): Promise<void> {
  for (const name of packages) {
    const folder = `${target}/licenses/${name.replace('/', '-').replace('@', '')}`;
    await mkdir(folder, { recursive: true });
    await cp(`${root}node_modules/${name}/LICENSE`, `${folder}/LICENSE.txt`);
    if (name.startsWith('@tensorpass/')) {
      await cp(`${root}node_modules/${name}/NOTICE`, `${folder}/NOTICE.txt`);
    }
  }
}

async function buildEngine(): Promise<void> {
  await rm(engineDir, { recursive: true, force: true });
  await build({
    ...shared,
    entryPoints: { engine: 'src/main.ts' },
    outdir: engineDir,
    define: { ...shared.define, SDK_VERSION: JSON.stringify(await sdkVersion()) },
  });
  await cp(`${root}pages/engine.html`, `${engineDir}/index.html`);
  await copyLicences(engineDir, ['@tensorpass/aiconnect']);
  const { size } = await stat(`${engineDir}/engine.js`);
  console.log(`engine.js ${(size / 1024).toFixed(1)} KB`);
}

const UI_PACKAGES = [
  '@tensorpass/aiconnect', '@tensorpass/aiconnect-react', '@tensorpass/aiconnect-design', 'react', 'react-dom',
];

async function buildLocal(): Promise<void> {
  await rm(localDir, { recursive: true, force: true });
  await build({
    ...shared,
    entryPoints: { local: 'src/local.tsx' },
    outdir: `${localDir}/static`,
    splitting: true,
    chunkNames: 'chunks/[name]-[hash]',
    define: {
      ...shared.define,
      SDK_VERSION: JSON.stringify(await sdkVersion()),
      SITE_KEY: 'undefined',
      OPENROUTER_MODEL: 'undefined',
    },
  });
  await cp(`${root}pages/local.html`, `${localDir}/index.html`);
  await copyLicences(`${localDir}/static`, UI_PACKAGES);
}

async function buildSite(): Promise<void> {
  const config = readConfig(process.env);
  await rm(siteDir, { recursive: true, force: true });
  await build({
    ...shared,
    entryPoints: { sheet: 'src/sheet.tsx', home: 'src/home.tsx', bridge: 'src/bridge.tsx' },
    outdir: `${siteDir}/static`,
    splitting: true,
    chunkNames: 'chunks/[name]-[hash]',
    define: {
      ...shared.define,
      SDK_VERSION: JSON.stringify(await sdkVersion()),
      SITE_KEY: config.siteKey ? JSON.stringify(config.siteKey) : 'undefined',
      OPENROUTER_MODEL: config.model ? JSON.stringify(config.model) : 'undefined',
    },
  });
  for (const folder of ['sheet', 'bridge', 'assets/wasl', '.well-known']) {
    await mkdir(`${siteDir}/${folder}`, { recursive: true });
  }
  await cp(`${root}pages/home.html`, `${siteDir}/index.html`);
  await cp(`${root}pages/sheet.html`, `${siteDir}/sheet/index.html`);
  await cp(`${root}pages/bridge.html`, `${siteDir}/bridge/index.html`);
  await cp(`${root}pages/return.html`, `${siteDir}/assets/wasl/index.html`);
  await cp(`${root}pages/return.css`, `${siteDir}/assets/wasl/return.css`);
  await writeFile(`${siteDir}/.well-known/assetlinks.json`, `${JSON.stringify(assetLinks(config), null, 2)}\n`);
  await writeFile(`${siteDir}/_headers`, headersFile());
  for (const [path, text] of Object.entries(apacheFiles())) {
    await writeFile(`${siteDir}/${path}`, text);
  }
  await copyLicences(`${siteDir}/static`, UI_PACKAGES);
}

const builds: Record<string, () => Promise<void>> = { engine: buildEngine, local: buildLocal, site: buildSite };

await builds[process.argv[2] ?? 'engine']?.();
