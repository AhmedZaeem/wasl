import { useEffect, useState } from 'react';
import type { JSX } from 'react';
import type { Locale } from '@tensorpass/aiconnect-react';
import { EngineLink } from './engineLink.ts';
import { keepConnected, returnAddress, takeToken, wipe } from './loopback.ts';
import type { Ending } from './loopback.ts';
import { mount } from './mount.tsx';
import { webviewVersion } from './page.ts';
import { EndedScreen, HomeScreen } from './screens.tsx';
import { WalletClient } from './walletClient.ts';
import { giveWay, keepSearching } from './walletSearch.ts';

declare const SDK_VERSION: string;

const token = takeToken();
const returnTo = returnAddress();
const client = new WalletClient();

const ending = new Promise<Ending>((resolve) => {
  if (!token) {
    giveWay(client, () => resolve('replaced'));
    return;
  }
  keepSearching(client);
  const link = new EngineLink(client, location.hostname, {
    sdk: SDK_VERSION,
    webview: webviewVersion(navigator.userAgent),
  });
  keepConnected(() => new WebSocket(`ws://${location.host}/wasl`, 'wasl'), { token, host: location.host }, {
    connect: (port) => link.connect(port),
    resume: (port) => link.resume(port),
    lost: () => link.lost(),
    ended: (how) => {
      link.end();
      resolve(how);
      if (how === 'gone') {
        void wipe(client);
      }
    },
  });
});

function LocalScreen({ locale }: { locale: Locale }): JSX.Element {
  const [ended, setEnded] = useState<Ending | null>(null);
  useEffect(() => void ending.then(setEnded), []);
  return ended
    ? <EndedScreen ending={ended} locale={locale} />
    : <HomeScreen client={client} locale={locale} returnTo={returnTo} />;
}

mount((locale) => <LocalScreen locale={locale} />);
