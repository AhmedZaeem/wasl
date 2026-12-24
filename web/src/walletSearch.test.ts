import type { ConnectionState } from '@tensorpass/aiconnect';
import { afterEach, beforeEach, expect, test, vi } from 'vitest';
import { FakeClient, FakeSession } from '../test/fakeClient.ts';
import { giveWay, keepSearching } from './walletSearch.ts';

let visibility: DocumentVisibilityState;
let looks: number;
const countLook = (): void => {
  looks += 1;
};

const show = (state: DocumentVisibilityState): void => {
  visibility = state;
  document.dispatchEvent(new Event('visibilitychange'));
};

beforeEach(() => {
  vi.useFakeTimers();
  visibility = 'visible';
  looks = 0;
  vi.spyOn(document, 'visibilityState', 'get').mockImplementation(() => visibility);
  document.addEventListener('resume', countLook);
});

afterEach(() => {
  document.removeEventListener('resume', countLook);
  vi.useRealTimers();
});

const start = (client = new FakeClient()): FakeClient => {
  const stop = keepSearching(client);
  stops.push(stop);
  return client;
};

const stops: Array<() => void> = [];
afterEach(() => stops.splice(0).forEach((stop) => stop()));

const comeBack = (): void => {
  show('hidden');
  show('visible');
};

test('looks for the wallet again after the visitor is back', () => {
  start();
  comeBack();

  vi.advanceTimersByTime(500);
  expect(looks).toBe(1);
  vi.advanceTimersByTime(1_000);
  expect(looks).toBe(2);
});

test('looks for nothing before the visitor leaves the page', () => {
  start();

  vi.advanceTimersByTime(60_000);

  expect(looks).toBe(0);
});

test('stops once the wallet is there', () => {
  const client = start();
  comeBack();
  vi.advanceTimersByTime(500);

  client.change({ status: 'connected', providerName: 'Claude', model: 'm', session: new FakeSession() });
  vi.advanceTimersByTime(60_000);

  expect(looks).toBe(1);
});

test('stops while the page is hidden', () => {
  start();
  comeBack();
  show('hidden');

  vi.advanceTimersByTime(60_000);

  expect(looks).toBe(0);
});

test('a second return starts one search, not two', () => {
  start();
  comeBack();
  comeBack();

  vi.advanceTimersByTime(500);

  expect(looks).toBe(1);
});

test('gives up once the wallet has dropped the session', () => {
  start();
  comeBack();
  vi.advanceTimersByTime(5 * 60_000);
  const before = looks;

  vi.advanceTimersByTime(10 * 60_000);

  expect(before).toBeGreaterThan(10);
  expect(looks).toBe(before);
});

const CONNECTED = { status: 'connected', providerName: 'Claude', model: 'm', session: new FakeSession() } as const;

class FakeChannel extends EventTarget {
  static readonly open = new Set<FakeChannel>();

  constructor() {
    super();
    FakeChannel.open.add(this);
  }

  postMessage(data: unknown): void {
    [...FakeChannel.open].filter((other) => other !== this)
      .forEach((other) => other.dispatchEvent(new MessageEvent('message', { data })));
  }

  close(): void {
    FakeChannel.open.delete(this);
  }
}

const secondCopy = (state?: ConnectionState): { client: FakeClient; left: () => number } => {
  const client = new FakeClient();
  if (state) {
    client.state = state;
  }
  const onLeft = vi.fn();
  stops.push(giveWay(client, onLeft));
  return { client, left: () => onLeft.mock.calls.length };
};

const countFreezes = (): (() => number) => {
  const onFreeze = vi.fn();
  document.addEventListener('freeze', onFreeze);
  stops.push(() => document.removeEventListener('freeze', onFreeze));
  return () => onFreeze.mock.calls.length;
};

test('the second copy lets go of the wallet when the visitor is back on the first', () => {
  vi.stubGlobal('BroadcastChannel', FakeChannel);
  const freezes = countFreezes();
  const copy = secondCopy(CONNECTED);
  start();
  expect(freezes()).toBe(0);

  comeBack();

  expect(freezes()).toBe(1);
  expect(copy.left()).toBe(1);
});

test('the second copy first finishes meeting the wallet', () => {
  vi.stubGlobal('BroadcastChannel', FakeChannel);
  const freezes = countFreezes();
  const copy = secondCopy();
  start();
  comeBack();
  expect(freezes()).toBe(0);

  copy.client.change(CONNECTED);

  expect(freezes()).toBe(1);
  expect(copy.left()).toBe(1);
});

test('the second copy lets go once', () => {
  vi.stubGlobal('BroadcastChannel', FakeChannel);
  const copy = secondCopy(CONNECTED);
  start();

  comeBack();
  comeBack();
  copy.client.change({ status: 'noWallet' });

  expect(copy.left()).toBe(1);
});

test('a copy opened after the return hears of it at the next look', () => {
  vi.stubGlobal('BroadcastChannel', FakeChannel);
  start();
  comeBack();
  const copy = secondCopy(CONNECTED);

  vi.advanceTimersByTime(500);

  expect(copy.left()).toBe(1);
});

test('a copy that let go has no session to come back with', () => {
  vi.stubGlobal('BroadcastChannel', FakeChannel);
  sessionStorage.setItem('session', 'kept');
  document.addEventListener('freeze', () => sessionStorage.setItem('session', 'kept until the freeze'), { once: true });
  secondCopy(CONNECTED);
  start();

  comeBack();

  expect(sessionStorage).toHaveLength(0);
});
