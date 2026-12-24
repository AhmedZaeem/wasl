import { expect, test } from 'vitest';
import { apacheFiles, assetLinks, headersFile, readConfig, RETURN_POLICY, sitePolicy } from './hosting.ts';

const FINGERPRINT = Array.from({ length: 32 }, () => 'AB').join(':');
const ENV = {
  WASL_SITE_KEY: 'site_1', WASL_ANDROID_PACKAGES: 'app.azma, app.lgtm', WASL_CERT_FINGERPRINTS: FINGERPRINT,
};

const directive = (policy: string, name: string): string[] => (
  policy.split('; ').find((part) => part.startsWith(`${name} `))?.split(' ').slice(1) ?? []
);

test('reads the settings of the hosted pages', () => {
  expect(readConfig(ENV)).toEqual({
    siteKey: 'site_1', model: undefined, packages: ['app.azma', 'app.lgtm'], fingerprints: [FINGERPRINT],
  });
});

test.each([
  [{ ...ENV, WASL_ANDROID_PACKAGES: 'not a package' }, 'WASL_ANDROID_PACKAGES'],
  [{ ...ENV, WASL_ANDROID_PACKAGES: '' }, 'WASL_ANDROID_PACKAGES'],
  [{ ...ENV, WASL_CERT_FINGERPRINTS: 'AB:CD' }, 'WASL_CERT_FINGERPRINTS'],
])('refuses wrong settings by name', (env, name) => {
  expect(() => readConfig(env)).toThrow(name);
});

test.each([undefined, '', ' '])('builds without a site key when it is %j', (key) => {
  expect(readConfig({ ...ENV, WASL_SITE_KEY: key }).siteKey).toBeUndefined();
});

test('lets the pages reach the providers and the wallet on the phone, and nothing else', () => {
  const sources = directive(sitePolicy(), 'connect-src');

  expect(sources.slice(0, 2)).toEqual(['https://openrouter.ai', 'https://plan.tensorpass.app']);
  expect(sources.slice(2)).toEqual(Array.from({ length: 10 }, (_, index) => `ws://127.0.0.1:${47760 + index}`));
});

test('runs only its own scripts and is never framed', () => {
  expect(directive(sitePolicy(), 'default-src')).toEqual(["'none'"]);
  expect(directive(sitePolicy(), 'script-src')).toEqual(["'self'"]);
  expect(directive(sitePolicy(), 'frame-ancestors')).toEqual(["'none'"]);
});

test('gives the return page no script and no network', () => {
  expect(RETURN_POLICY).not.toContain('script-src');
  expect(RETURN_POLICY).not.toContain('connect-src');
});

test('sends one policy for each path and never leaks the address', () => {
  const file = headersFile();
  const blocks = file.trim().split('\n\n');
  const paths = blocks.map((block) => block.split('\n')[0]);

  expect(paths).toEqual(['/', '/sheet/*', '/bridge/*', '/assets/wasl/*', '/static/*', '/.well-known/assetlinks.json']);
  for (const block of blocks) {
    expect(block).toContain('  Referrer-Policy: no-referrer');
    expect(block).toContain('  X-Content-Type-Options: nosniff');
    expect(block.match(/Content-Security-Policy/g)).toHaveLength(1);
  }
  expect(blocks[5]).toContain('  Content-Type: application/json');
});

test('gives Apache one policy for the site and a stricter one where no script runs', () => {
  const files = apacheFiles();
  const policy = (path: string) => /Content-Security-Policy "([^"]*)"/.exec(files[path] ?? '')?.[1];

  expect(Object.keys(files)).toEqual(['.htaccess', 'assets/wasl/.htaccess', '.well-known/.htaccess']);
  expect(policy('.htaccess')).toBe(sitePolicy());
  expect(policy('assets/wasl/.htaccess')).toBe(RETURN_POLICY);
  expect(policy('.well-known/.htaccess')).toBe(RETURN_POLICY);
  for (const file of Object.values(files)) {
    expect(file).toContain('Header always set Referrer-Policy "no-referrer"');
    expect(file).toContain('Header always set X-Content-Type-Options "nosniff"');
    expect(file).toContain('Header always set Cache-Control "no-cache"');
  }
  expect(files['.htaccess']).toContain('Options -Indexes');
  expect(files['.well-known/.htaccess']).toContain('AddType application/json .json');
});

test('names each app for links and for the message channel', () => {
  const links = assetLinks({ packages: ['app.azma', 'app.lgtm'], fingerprints: [FINGERPRINT] });

  expect(links).toHaveLength(2);
  expect(links[0]).toEqual({
    relation: ['delegate_permission/common.handle_all_urls', 'delegate_permission/common.use_as_origin'],
    target: { namespace: 'android_app', package_name: 'app.azma', sha256_cert_fingerprints: [FINGERPRINT] },
  });
});
