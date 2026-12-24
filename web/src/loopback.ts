import type { WaslPort } from './host.ts';

const PREFIX = '#wasl=';
const STORAGE_KEY = 'wasl.token';
const APP_KEY = 'wasl.app';
const TOKEN = /^[\w-]{22}$/;
const APP = /^[a-z]\w*(\.[a-z]\w*)+$/i;
const RETRY_MS = 1000;
const MAX_TRIES = 5;
const REPLACED = 4001;
const DISCONNECT_MS = 2000;

export type Ending = 'gone' | 'stranger' | 'replaced';

export interface PortUser {
  connect(port: WaslPort): void;
  resume(port: WaslPort): void;
  lost(): void;
  ended(ending: Ending): void;
}

export interface Secret {
  token: string;
  host: string;
}

const encoder = new TextEncoder();

export function takeToken(): string | null {
  if (location.hash.startsWith(PREFIX)) {
    const [token = '', app = ''] = location.hash.slice(PREFIX.length).split('&app=');
    history.replaceState(null, '', location.pathname);
    if (TOKEN.test(token)) {
      sessionStorage.setItem(STORAGE_KEY, token);
      if (APP.test(app)) {
        sessionStorage.setItem(APP_KEY, app);
      }
    }
  }
  return sessionStorage.getItem(STORAGE_KEY);
}

export function returnAddress(): string | null {
  const app = sessionStorage.getItem(APP_KEY);
  return app && `wasl-return://${app}/back`;
}

function toBase64Url(bytes: Uint8Array): string {
  return btoa(String.fromCharCode(...bytes)).replaceAll('+', '-').replaceAll('/', '_').replaceAll('=', '');
}

export async function signFor(token: string, text: string): Promise<string> {
  const algorithm = { name: 'HMAC', hash: 'SHA-256' };
  const key = await crypto.subtle.importKey('raw', encoder.encode(token), algorithm, false, ['sign']);
  return toBase64Url(new Uint8Array(await crypto.subtle.sign('HMAC', key, encoder.encode(text))));
}

interface Proofs {
  own: string;
  next: string;
}

async function proofsFor(answer: string, nonce: string, { token, host }: Secret): Promise<Proofs | null> {
  const [appNonce, ...offered] = answer.split('.');
  const sign = (purpose: string) => signFor(token, `${purpose}|${host}|${nonce}|${appNonce}`);
  if (!offered.includes(await sign('app'))) {
    return null;
  }
  return { own: await sign('page'), next: await sign('next') };
}

export function keepConnected(open: () => WebSocket, { token, host }: Secret, user: PortUser): void {
  let current = token;
  let hasMet = false;
  let tries = 0;

  const attempt = (): void => {
    const socket = open();
    const port: WaslPort = { postMessage: (message) => socket.send(message), onmessage: null };
    const nonce = toBase64Url(crypto.getRandomValues(new Uint8Array(16)));
    let isAnswered = false;
    let next: string | null = null;
    let isProven = false;
    let isClosed = false;
    const tellVisibility = (): void => socket.send(document.visibilityState === 'visible' ? 'shown' : 'hidden');

    const prove = async (answer: string): Promise<void> => {
      const proofs = await proofsFor(answer, nonce, { token: current, host });
      if (isClosed) {
        return;
      }
      if (!proofs) {
        socket.close();
        return;
      }
      next = proofs.next;
      socket.send(proofs.own);
    };

    const begin = (verdict: string, renewed: string): void => {
      if (verdict === 'renew') {
        current = renewed;
        sessionStorage.setItem(STORAGE_KEY, renewed);
        socket.send('kept');
      } else if (verdict !== 'proven') {
        socket.close();
        return;
      }
      const isBack = hasMet;
      isProven = true;
      hasMet = true;
      tries = 0;
      tellVisibility();
      document.addEventListener('visibilitychange', tellVisibility);
      if (isBack) {
        user.resume(port);
      } else {
        user.connect(port);
      }
    };

    socket.addEventListener('open', () => socket.send(nonce));
    socket.addEventListener('message', (event) => {
      if (isProven) {
        port.onmessage?.(event);
      } else if (next) {
        begin(String(event.data), next);
      } else if (!isAnswered) {
        isAnswered = true;
        void prove(String(event.data));
      }
    });
    socket.addEventListener('close', (event) => {
      isClosed = true;
      document.removeEventListener('visibilitychange', tellVisibility);
      if (isProven) {
        user.lost();
      } else {
        tries += 1;
      }
      if (event.code === REPLACED) {
        user.ended('replaced');
      } else if (tries >= MAX_TRIES) {
        user.ended(hasMet ? 'gone' : 'stranger');
      } else {
        setTimeout(attempt, RETRY_MS);
      }
    });
  };

  attempt();
}

export async function wipe(client: { disconnect(): Promise<void> }): Promise<void> {
  const timeout = new Promise<void>((resolve) => setTimeout(resolve, DISCONNECT_MS));
  await Promise.race([client.disconnect().catch(() => undefined), timeout]);
  localStorage.clear();
  sessionStorage.clear();
}
