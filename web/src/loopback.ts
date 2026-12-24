import type { WaslPort } from './host.ts';

const PREFIX = '#wasl=';
const STORAGE_KEY = 'wasl.token';
const TOKEN = /^[\w-]{22}$/;
const RETRY_MS = 1000;
const MAX_TRIES = 5;
const REPLACED = 4001;
const DISCONNECT_MS = 2000;

export type Ending = 'gone' | 'stranger' | 'replaced';

export interface PortUser {
  connect(port: WaslPort): void;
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
    const token = location.hash.slice(PREFIX.length);
    history.replaceState(null, '', location.pathname);
    if (TOKEN.test(token)) {
      sessionStorage.setItem(STORAGE_KEY, token);
    }
  }
  return sessionStorage.getItem(STORAGE_KEY);
}

function toBase64Url(bytes: Uint8Array): string {
  return btoa(String.fromCharCode(...bytes)).replaceAll('+', '-').replaceAll('/', '_').replaceAll('=', '');
}

export async function signFor(token: string, text: string): Promise<string> {
  const algorithm = { name: 'HMAC', hash: 'SHA-256' };
  const key = await crypto.subtle.importKey('raw', encoder.encode(token), algorithm, false, ['sign']);
  return toBase64Url(new Uint8Array(await crypto.subtle.sign('HMAC', key, encoder.encode(text))));
}

async function proofFor(answer: string, nonce: string, { token, host }: Secret): Promise<string | null> {
  const [appNonce, appProof] = answer.split('.');
  const expected = await signFor(token, `app|${host}|${nonce}|${appNonce}`);
  return appProof === expected ? signFor(token, `page|${host}|${nonce}|${appNonce}`) : null;
}

export function keepConnected(open: () => WebSocket, secret: Secret, user: PortUser): void {
  let hasMet = false;
  let tries = 0;

  const attempt = (): void => {
    const socket = open();
    const port: WaslPort = { postMessage: (message) => socket.send(message), onmessage: null };
    const nonce = toBase64Url(crypto.getRandomValues(new Uint8Array(16)));
    let isAnswered = false;
    let isProven = false;
    let isClosed = false;

    const prove = async (answer: string): Promise<void> => {
      const proof = await proofFor(answer, nonce, secret);
      if (isClosed) {
        return;
      }
      if (!proof) {
        socket.close();
        return;
      }
      socket.send(proof);
      isProven = true;
      hasMet = true;
      tries = 0;
      user.connect(port);
    };

    socket.addEventListener('open', () => socket.send(nonce));
    socket.addEventListener('message', (event) => {
      if (isProven) {
        port.onmessage?.(event);
      } else if (!isAnswered) {
        isAnswered = true;
        void prove(String(event.data));
      }
    });
    socket.addEventListener('close', (event) => {
      isClosed = true;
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
