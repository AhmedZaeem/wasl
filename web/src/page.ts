import { AiConnect } from '@tensorpass/aiconnect';
import type { AiConnectOptions } from '@tensorpass/aiconnect';
import { startEngine } from './engine.ts';
import type { EngineClient } from './engine.ts';
import { connectHost } from './host.ts';
import type { WaslPort } from './host.ts';

export interface PageOptions {
  sdk: string;
  userAgent: string;
  create?: (options: AiConnectOptions) => EngineClient;
}

export function webviewVersion(userAgent: string): string {
  return /\bChrome\/([\d.]+)/.exec(userAgent)?.[1] ?? 'unknown';
}

export async function openEngine(port: WaslPort, options: PageOptions): Promise<void> {
  const { sdk, userAgent, create = (settings) => new AiConnect(settings) } = options;
  const { host, init } = await connectHost(port, { sdk, webview: webviewVersion(userAgent) });
  startEngine(host, init, create({ openRouterModel: init.model, siteKey: init.siteKey, freeAnswers: false }));
}
