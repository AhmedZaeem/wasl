import { EngineLink } from './engineLink.ts';
import { createClient, mount } from './mount.tsx';
import { webviewVersion } from './page.ts';
import { HomeScreen } from './screens.tsx';

declare const SDK_VERSION: string;

const client = createClient();
const link = new EngineLink(client, location.hostname, {
  sdk: SDK_VERSION,
  webview: webviewVersion(navigator.userAgent),
});
window.addEventListener('message', (event) => link.accept(event));

mount((locale) => <HomeScreen client={client} locale={locale} />);
