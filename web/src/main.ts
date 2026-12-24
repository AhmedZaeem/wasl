import type { WaslPort } from './host.ts';
import { openEngine } from './page.ts';

declare const SDK_VERSION: string;
declare const waslHost: WaslPort | undefined;

if (typeof waslHost !== 'undefined') {
  void openEngine(waslHost, { sdk: SDK_VERSION, userAgent: navigator.userAgent });
}
