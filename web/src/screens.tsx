import type { AiConnect } from '@tensorpass/aiconnect';
import { AiChatInline, AiConnectProvider, ConnectButton, useAiConnect } from '@tensorpass/aiconnect-react';
import type { Locale } from '@tensorpass/aiconnect-react';
import { useEffect, useState } from 'react';
import type { JSX } from 'react';
import type { Ending } from './loopback.ts';
import type { SheetLink } from './sheetLink.ts';
import { wordsOf } from './words.ts';

interface ScreenProps {
  client: AiConnect;
  locale: Locale;
}

export function SheetScreen({ client, link, locale }: ScreenProps & { link: SheetLink }): JSX.Element {
  const [system, setSystem] = useState<string | null>(null);
  useEffect(() => {
    let shown = true;
    void link.ready.then((init) => shown && setSystem(init.system ?? ''));
    return () => {
      shown = false;
    };
  }, [link]);

  return (
    <AiConnectProvider client={client} locale={locale}>
      {system === null
        ? <p className="wasl-note">{wordsOf(locale).waiting}</p>
        : <AiChatInline system={system} tools={link.tools} attachments={{}} />}
    </AiConnectProvider>
  );
}

function HomeCard(): JSX.Element {
  const { state, locale } = useAiConnect();
  const words = wordsOf(locale);
  return (
    <main className="wasl-home">
      <h1>Wasl</h1>
      <p>{state.status === 'connected' ? words.linked : words.link}</p>
      <ConnectButton />
    </main>
  );
}

export function HomeScreen({ client, locale }: ScreenProps): JSX.Element {
  return (
    <AiConnectProvider client={client} locale={locale}>
      <HomeCard />
    </AiConnectProvider>
  );
}

export function EndedScreen({ ending, locale }: { ending: Ending; locale: Locale }): JSX.Element {
  const words = wordsOf(locale);
  return <p className="wasl-note">{ending === 'replaced' ? words.replaced : words.ended}</p>;
}
