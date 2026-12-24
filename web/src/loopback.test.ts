import { afterEach, beforeEach, expect, test, vi } from 'vitest';
import type { WaslPort } from './host.ts';
import { keepConnected, returnAddress, signFor, takeToken, wipe } from './loopback.ts';

const TOKEN = 'abcdefghijklmnopqrstuv';
const HOST = '127.0.0.1:4000';
const APP_NONCE = 'B'.repeat(22);

class FakeSocket extends EventTarget {
  readonly sent: string[] = [];

  send(text: string): void {
    this.sent.push(text);
  }

  opens(): void {
    this.dispatchEvent(new Event('open'));
  }

  close(): void {
    this.closes();
  }

  closes(code = 1006): void {
    this.dispatchEvent(new CloseEvent('close', { code }));
  }

  says(data: string): void {
    this.dispatchEvent(new MessageEvent('message', { data }));
  }
}

beforeEach(() => {
  sessionStorage.clear();
  vi.useFakeTimers({ toFake: ['setTimeout'] });
});

afterEach(() => {
  vi.useRealTimers();
  vi.restoreAllMocks();
});

test('takes the token out of the address and keeps it for a reload', () => {
  history.replaceState(null, '', `/bridge/#wasl=${TOKEN}`);

  expect(takeToken()).toBe(TOKEN);
  expect(location.hash).toBe('');
  expect(takeToken()).toBe(TOKEN);
});

test('leaves every other fragment alone', () => {
  history.replaceState(null, '', '/bridge/#tensorpass-bind=a.b');

  expect(takeToken()).toBeNull();
  expect(location.hash).toBe('#tensorpass-bind=a.b');
});

test('a fragment that is not a token is not kept', () => {
  history.replaceState(null, '', '/bridge/#wasl=../x');

  expect(takeToken()).toBeNull();
  expect(sessionStorage).toHaveLength(0);
});

test('takes the app to go back to out of the address and keeps it for a reload', () => {
  history.replaceState(null, '', `/#wasl=${TOKEN}&app=dev.wasl.My_app`);

  expect(takeToken()).toBe(TOKEN);
  expect(location.hash).toBe('');
  expect(returnAddress()).toBe('wasl-return://dev.wasl.My_app/back');
  expect(takeToken()).toBe(TOKEN);
  expect(returnAddress()).toBe('wasl-return://dev.wasl.My_app/back');
});

test('knows no way back without an app', () => {
  history.replaceState(null, '', `/#wasl=${TOKEN}`);
  takeToken();

  expect(returnAddress()).toBeNull();
});

test.each(['', 'nodots', '1a.b', 'a.b/../c', 'a.b"onclick=', 'a..b'])('does not go back to %j', (app) => {
  history.replaceState(null, '', `/#wasl=${TOKEN}&app=${app}`);

  expect(takeToken()).toBe(TOKEN);
  expect(returnAddress()).toBeNull();
});

test('makes the proofs the app makes', async () => {
  const nonces = `${'A'.repeat(22)}|${APP_NONCE}`;

  expect(await signFor(TOKEN, `app|${HOST}|${nonces}`)).toBe('npaqdToFeSAG0iRqkR-bIOXxkZ8X3Py0lwyfHq-yImU');
  expect(await signFor(TOKEN, `page|${HOST}|${nonces}`)).toBe('6SX3pOHtTtut1wN_DpvT8QJvQ-r0hx-3MmmXXsxvqE8');
});

async function until(isDone: () => boolean): Promise<void> {
  const deadline = performance.now() + 3000;
  while (performance.now() < deadline && !isDone()) {
    await new Promise((resolve) => setImmediate(resolve));
  }
  expect(isDone()).toBe(true);
}

function connected() {
  const sockets: FakeSocket[] = [];
  const ports: WaslPort[] = [];
  const resumed: WaslPort[] = [];
  const lost = vi.fn();
  const ended = vi.fn();
  keepConnected(
    () => {
      const socket = new FakeSocket();
      sockets.push(socket);
      return socket as unknown as WebSocket;
    },
    { token: TOKEN, host: HOST },
    { connect: (port) => ports.push(port), resume: (port) => resumed.push(port), lost, ended },
  );
  const last = () => sockets.at(-1) as FakeSocket;
  const answer = async (...tokens: string[]) => {
    const socket = last();
    socket.opens();
    const nonce = socket.sent[0] as string;
    const proofs = await Promise.all(tokens.map((token) => signFor(token, `app|${HOST}|${nonce}|${APP_NONCE}`)));
    socket.says([APP_NONCE, ...proofs].join('.'));
    return { socket, nonce };
  };
  const prove = async (verdict = 'proven', ...tokens: string[]) => {
    const { socket, nonce } = await answer(...(tokens.length ? tokens : [TOKEN]));
    await until(() => socket.sent.length === 2);
    socket.says(verdict);
    return nonce;
  };
  const retry = () => {
    last().closes();
    vi.advanceTimersByTime(1000);
  };
  return { sockets, ports, resumed, lost, ended, answer, prove, retry };
}

test('gives a port once the app proved itself, and carries both ways', async () => {
  const { sockets, ports, prove } = connected();
  await prove();
  expect(ports).toHaveLength(1);
  const heard = vi.fn();
  (ports[0] as WaslPort).onmessage = heard;

  sockets[0]?.says('in');
  ports[0]?.postMessage('out');

  const [nonce, proof, , message] = sockets[0]?.sent ?? [];
  expect(nonce).toMatch(/^[\w-]{22}$/);
  expect(proof).toBe(await signFor(TOKEN, `page|${HOST}|${nonce}|${APP_NONCE}`));
  expect(message).toBe('out');
  expect(heard).toHaveBeenCalledTimes(1);
  expect(heard).toHaveBeenCalledWith(expect.objectContaining({ data: 'in' }));
});

test('gives an app with another token neither a proof nor a port', async () => {
  const { sockets, ports, answer } = connected();
  let closed = false;
  sockets[0]?.addEventListener('close', () => {
    closed = true;
  });

  await answer('another-token-12345678');
  await until(() => closed);

  expect(sockets[0]?.sent).toHaveLength(1);
  expect(sockets[0]?.sent.join()).not.toContain(TOKEN);
  expect(ports).toHaveLength(0);
});

test('takes one answer only', async () => {
  const { sockets, answer } = connected();

  await Promise.all([answer(TOKEN), answer(TOKEN)]);
  await until(() => (sockets[0]?.sent.length ?? 0) > 2);
  await new Promise((resolve) => setImmediate(resolve));

  expect(sockets[0]?.sent.filter((text) => text.length === 43)).toHaveLength(1);
});

test('gives no port before the app took the proof', async () => {
  const { sockets, ports, answer } = connected();
  await answer(TOKEN);
  await until(() => sockets[0]?.sent.length === 2);

  expect(ports).toHaveLength(0);
  sockets[0]?.says('something else');

  expect(ports).toHaveLength(0);
});

test('trades the token of the address for one that was never sent', async () => {
  const { sockets, ports, resumed, prove, retry } = connected();

  const nonce = await prove('renew');

  const kept = await signFor(TOKEN, `next|${HOST}|${nonce}|${APP_NONCE}`);
  expect(sessionStorage.getItem('wasl.token')).toBe(kept);
  expect(sockets[0]?.sent.slice(2)).toEqual(['kept', 'shown']);
  expect(ports).toHaveLength(1);

  retry();
  await prove('proven', 'an-older-token', kept);
  expect(resumed).toHaveLength(1);
  expect(sockets[1]?.sent).not.toContain('kept');
});

test('asks with a new nonce each time', () => {
  const { sockets, retry } = connected();
  sockets[0]?.opens();
  retry();
  sockets[1]?.opens();

  expect(sockets[0]?.sent[0]).not.toBe(sockets[1]?.sent[0]);
});

function turns(visibility: DocumentVisibilityState): void {
  vi.spyOn(document, 'visibilityState', 'get').mockReturnValue(visibility);
  document.dispatchEvent(new Event('visibilitychange'));
}

test('tells the app whether the page is visible once it is proven, and on each change', async () => {
  const page = connected();
  turns('hidden');
  await page.prove();
  const { sent } = page.sockets[0] as FakeSocket;
  expect(sent.slice(2)).toEqual(['hidden']);

  turns('visible');

  expect(sent.slice(2)).toEqual(['hidden', 'shown']);
});

test('tells a renewed app after it kept the token', async () => {
  const page = connected();
  turns('visible');
  await page.prove('renew');

  expect((page.sockets[0] as FakeSocket).sent.slice(2)).toEqual(['kept', 'shown']);
});

test('says nothing on a socket that was lost', async () => {
  const page = connected();
  await page.prove();
  const { sent } = page.sockets[0] as FakeSocket;
  page.retry();
  const before = sent.length;

  turns('hidden');

  expect(sent).toHaveLength(before);
});

test('goes on a second after the socket was lost', async () => {
  const { sockets, ports, resumed, lost, prove } = connected();
  await prove();
  expect(ports).toHaveLength(1);

  sockets[0]?.closes();
  expect(lost).toHaveBeenCalledTimes(1);
  expect(sockets).toHaveLength(1);
  vi.advanceTimersByTime(1000);
  await prove();

  expect(resumed).toHaveLength(1);
  expect(ports).toHaveLength(1);
});

test('ends after five tries without the app it knew', async () => {
  const { sockets, ports, ended, prove, retry } = connected();
  await prove();
  expect(ports).toHaveLength(1);
  retry();
  for (let attempt = 0; attempt < 4; attempt += 1) {
    retry();
  }
  expect(ended).not.toHaveBeenCalled();

  retry();

  expect(ended).toHaveBeenCalledExactlyOnceWith('gone');
  expect(sockets).toHaveLength(6);
});

test('a page that never met its app ends without calling it gone', () => {
  const { lost, ended, retry } = connected();

  for (let attempt = 0; attempt < 5; attempt += 1) {
    retry();
  }

  expect(lost).not.toHaveBeenCalled();
  expect(ended).toHaveBeenCalledExactlyOnceWith('stranger');
});

test('stops when another tab took its place', async () => {
  const { sockets, ports, lost, ended, prove } = connected();
  await prove();
  expect(ports).toHaveLength(1);

  sockets[0]?.closes(4001);
  vi.advanceTimersByTime(10_000);

  expect(lost).toHaveBeenCalledTimes(1);
  expect(ended).toHaveBeenCalledExactlyOnceWith('replaced');
  expect(sockets).toHaveLength(1);
});

test('wipes the storage after telling the wallet', async () => {
  localStorage.setItem('tensorpass.localConnection.binding', 'secret');
  sessionStorage.setItem('wasl.token', TOKEN);
  const disconnect = vi.fn(async () => expect(localStorage).toHaveLength(1));

  await wipe({ disconnect });

  expect(disconnect).toHaveBeenCalledTimes(1);
  expect(localStorage).toHaveLength(0);
  expect(sessionStorage).toHaveLength(0);
});

test('wipes the storage when the wallet fails or does not answer', async () => {
  localStorage.setItem('a', '1');
  await wipe({ disconnect: () => Promise.reject(new Error('gone')) });
  expect(localStorage).toHaveLength(0);

  localStorage.setItem('a', '1');
  const wiped = wipe({ disconnect: () => new Promise(() => undefined) });
  vi.advanceTimersByTime(2000);
  await wiped;
  expect(localStorage).toHaveLength(0);
});
