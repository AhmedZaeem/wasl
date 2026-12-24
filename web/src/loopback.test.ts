import { afterEach, beforeEach, expect, test, vi } from 'vitest';
import type { WaslPort } from './host.ts';
import { keepConnected, takeToken } from './loopback.ts';

const TOKEN = 'abcdefghijklmnopqrstuv';

class FakeSocket extends EventTarget {
  readonly sent: string[] = [];

  send(text: string): void {
    this.sent.push(text);
  }

  opens(): void {
    this.dispatchEvent(new Event('open'));
  }

  closes(): void {
    this.dispatchEvent(new Event('close'));
  }

  says(data: string): void {
    this.dispatchEvent(new MessageEvent('message', { data }));
  }
}

beforeEach(() => {
  sessionStorage.clear();
  vi.useFakeTimers();
});

afterEach(() => vi.useRealTimers());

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

function connected() {
  const sockets: FakeSocket[] = [];
  const ports: WaslPort[] = [];
  const lost = vi.fn();
  keepConnected(
    () => {
      const socket = new FakeSocket();
      sockets.push(socket);
      return socket as unknown as WebSocket;
    },
    { connect: (port) => ports.push(port), lost },
  );
  return { sockets, ports, lost };
}

test('gives a port once the socket opens, and carries both ways', () => {
  const { sockets, ports } = connected();
  expect(ports).toHaveLength(0);
  sockets[0]?.opens();
  const heard = vi.fn();
  (ports[0] as WaslPort).onmessage = heard;

  sockets[0]?.says('in');
  ports[0]?.postMessage('out');

  expect(heard).toHaveBeenCalledWith(expect.objectContaining({ data: 'in' }));
  expect(sockets[0]?.sent).toEqual(['out']);
});

test('connects again a second after the app went away', () => {
  const { sockets, ports, lost } = connected();
  sockets[0]?.opens();

  sockets[0]?.closes();
  expect(lost).toHaveBeenCalledTimes(1);
  expect(sockets).toHaveLength(1);
  vi.advanceTimersByTime(1000);
  sockets[1]?.opens();

  expect(ports).toHaveLength(2);
});

test('a socket that never opened loses nothing', () => {
  const { sockets, lost } = connected();

  sockets[0]?.closes();
  vi.advanceTimersByTime(1000);

  expect(lost).not.toHaveBeenCalled();
  expect(sockets).toHaveLength(2);
});
