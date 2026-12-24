import { LOCAL_CONNECT_SOURCES } from '@tensorpass/aiconnect/local-connection';

export interface HostedConfig {
  siteKey?: string;
  model?: string;
  packages: string[];
  fingerprints: string[];
}

export interface AssetLink {
  relation: string[];
  target: { namespace: 'android_app'; package_name: string; sha256_cert_fingerprints: string[] };
}

const PACKAGE = /^[a-zA-Z]\w*(\.[a-zA-Z]\w*)+$/;
const FINGERPRINT = /^[0-9A-F]{2}(:[0-9A-F]{2}){31}$/;

const CLOSED = [
  "default-src 'none'",
  "object-src 'none'",
  "base-uri 'none'",
  "form-action 'none'",
  "frame-ancestors 'none'",
];

export const RETURN_POLICY = [...CLOSED, "style-src 'self'"].join('; ');

export function sitePolicy(): string {
  const reachable = ['https://openrouter.ai', 'https://plan.tensorpass.app', ...LOCAL_CONNECT_SOURCES];
  return [
    ...CLOSED,
    "script-src 'self'",
    "style-src 'self'",
    "img-src 'self' data: blob:",
    `connect-src ${reachable.join(' ')}`,
  ].join('; ');
}

function listOf(value: string | undefined, shape: RegExp, name: string): string[] {
  const items = (value ?? '').split(',').map((item) => item.trim()).filter(Boolean);
  if (!items.length || !items.every((item) => shape.test(item))) {
    throw new Error(`${name} is missing or malformed`);
  }
  return items;
}

export function readConfig(env: Record<string, string | undefined>): HostedConfig {
  return {
    siteKey: env.WASL_SITE_KEY?.trim() || undefined,
    model: env.WASL_OPENROUTER_MODEL?.trim() || undefined,
    packages: listOf(env.WASL_ANDROID_PACKAGES, PACKAGE, 'WASL_ANDROID_PACKAGES'),
    fingerprints: listOf(env.WASL_CERT_FINGERPRINTS, FINGERPRINT, 'WASL_CERT_FINGERPRINTS'),
  };
}

export function headersFile(): string {
  const site = sitePolicy();
  const blocks: [string, string, string[]][] = [
    ['/', site, []],
    ['/sheet/*', site, []],
    ['/bridge/*', site, []],
    ['/assets/wasl/*', RETURN_POLICY, []],
    ['/static/*', site, []],
    ['/.well-known/assetlinks.json', RETURN_POLICY, ['Content-Type: application/json']],
  ];
  return blocks.map(([path, policy, extra]) => [
    path,
    `  Content-Security-Policy: ${policy}`,
    '  Referrer-Policy: no-referrer',
    '  X-Content-Type-Options: nosniff',
    ...extra.map((header) => `  ${header}`),
  ].join('\n')).join('\n\n') + '\n';
}

function apacheFile(policy: string, extra: string[]): string {
  return [
    ...extra,
    `Header always set Content-Security-Policy "${policy}"`,
    'Header always set Referrer-Policy "no-referrer"',
    'Header always set X-Content-Type-Options "nosniff"',
    'Header always set Cache-Control "no-cache"',
  ].join('\n') + '\n';
}

export function apacheFiles(): Record<string, string> {
  return {
    '.htaccess': apacheFile(sitePolicy(), ['Options -Indexes']),
    'assets/wasl/.htaccess': apacheFile(RETURN_POLICY, []),
    '.well-known/.htaccess': apacheFile(RETURN_POLICY, ['AddType application/json .json']),
  };
}

export function assetLinks({ packages, fingerprints }: Pick<HostedConfig, 'packages' | 'fingerprints'>): AssetLink[] {
  return packages.map((name) => ({
    relation: ['delegate_permission/common.handle_all_urls', 'delegate_permission/common.use_as_origin'],
    target: { namespace: 'android_app', package_name: name, sha256_cert_fingerprints: fingerprints },
  }));
}
