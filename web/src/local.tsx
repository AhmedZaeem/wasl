import { EngineLink } from './engineLink.ts';
import { keepConnected, takeToken } from './loopback.ts';
import { createClient, mount } from './mount.tsx';
import { webviewVersion } from './page.ts';
import { HomeScreen } from './screens.tsx';

declare const SDK_VERSION: string;

const token = takeToken();
const client = createClient();

if (token) {
  const link = new EngineLink(client, location.hostname, {
    sdk: SDK_VERSION,
    webview: webviewVersion(navigator.userAgent),
  });
  keepConnected(() => new WebSocket(`ws://${location.host}/wasl`, ['wasl', token]), link);
}

mount((locale) => <HomeScreen client={client} locale={locale} />);
