import { expect, test } from 'vitest';
import { assetLinks, headersFile, readConfig, RETURN_POLICY, sitePolicy } from './hosting.ts';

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
  [{ ...ENV, WASL_SITE_KEY: '' }, 'WASL_SITE_KEY'],
  [{ ...ENV, WASL_ANDROID_PACKAGES: 'not a package' }, 'WASL_ANDROID_PACKAGES'],
  [{ ...ENV, WASL_ANDROID_PACKAGES: '' }, 'WASL_ANDROID_PACKAGES'],
  [{ ...ENV, WASL_CERT_FINGERPRINTS: 'AB:CD' }, 'WASL_CERT_FINGERPRINTS'],
])('refuses wrong settings by name', (env, name) => {
  expect(() => readConfig(env)).toThrow(name);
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

  expect(paths).toEqual(['/', '/sheet/*', '/assets/wasl/*', '/static/*', '/.well-known/assetlinks.json']);
  for (const block of blocks) {
    expect(block).toContain('  Referrer-Policy: no-referrer');
    expect(block).toContain('  X-Content-Type-Options: nosniff');
    expect(block.match(/Content-Security-Policy/g)).toHaveLength(1);
  }
  expect(blocks[4]).toContain('  Content-Type: application/json');
});

test('names each app for links and for the message channel', () => {
  const links = assetLinks({ packages: ['app.azma', 'app.lgtm'], fingerprints: [FINGERPRINT] });

  expect(links).toHaveLength(2);
  expect(links[0]).toEqual({
    relation: ['delegate_permission/common.handle_all_urls', 'delegate_permission/common.use_as_origin'],
    target: { namespace: 'android_app', package_name: 'app.azma', sha256_cert_fingerprints: [FINGERPRINT] },
  });
});
