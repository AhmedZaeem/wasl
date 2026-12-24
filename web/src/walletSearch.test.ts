import { afterEach, beforeEach, expect, test, vi } from 'vitest';
import { FakeClient, FakeSession } from '../test/fakeClient.ts';
import { keepSearching } from './walletSearch.ts';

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

  vi.advanceTimersByTime(1_000);
  expect(looks).toBe(1);
  vi.advanceTimersByTime(2_000);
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
  vi.advanceTimersByTime(1_000);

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

  vi.advanceTimersByTime(1_000);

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
