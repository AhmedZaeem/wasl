import type { WaslPort } from './host.ts';

const PREFIX = '#wasl=';
const STORAGE_KEY = 'wasl.token';
const TOKEN = /^[\w-]{22}$/;
const RETRY_MS = 1000;

export interface PortUser {
  connect(port: WaslPort): void;
  lost(): void;
}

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

export function keepConnected(open: () => WebSocket, user: PortUser): void {
  const socket = open();
  const port: WaslPort = { postMessage: (message) => socket.send(message), onmessage: null };
  let isOpen = false;
  socket.addEventListener('open', () => {
    isOpen = true;
    user.connect(port);
  });
  socket.addEventListener('message', (event) => port.onmessage?.(event));
  socket.addEventListener('close', () => {
    if (isOpen) {
      user.lost();
    }
    setTimeout(() => keepConnected(open, user), RETRY_MS);
  });
}
