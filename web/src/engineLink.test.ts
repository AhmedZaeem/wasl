import { expect, test, vi } from 'vitest';
import { FakeClient, FakeSession, says } from '../test/fakeClient.ts';
import type { Answer } from '../test/fakeClient.ts';
import { FakePort, settle } from '../test/fakePort.ts';
import { appOrigins } from './appOrigins.ts';
import { EngineLink } from './engineLink.ts';

const ORIGIN = 'android-app://wasl.example/app.lgtm';
const ORIGINS = appOrigins('wasl.example', ['app.azma', 'app.lgtm']);

const offer = (origin: string, port: FakePort): MessageEvent => (
  { origin, ports: [port], data: '' } as unknown as MessageEvent
);

function open(...answers: Answer[]) {
  const session = new FakeSession(...answers);
  const client = new FakeClient(session);
  const link = new EngineLink(client, ORIGINS, { sdk: '1', webview: '2' });
  const port = new FakePort();
  link.accept(offer(ORIGIN, port));
  return { client, link, port, session };
}

const ask = (port: FakePort, turnId = 't1'): void => (
  port.receive('ask', { turnId, system: 's', history: [], userText: 'hi', tools: [] })
);

test('greets the app on the port it gave, then answers its init with the state', () => {
  const { port } = open();
  expect(port.sent).toEqual([{ v: 1, type: 'ready', sdk: '1', webview: '2' }]);

  port.receive('init');

  expect(port.of('state')).toMatchObject([{ status: 'connected', account: 'openrouter' }]);
});

test('answers a question from the app', async () => {
  const { port } = open(says('hel', 'lo'));
  port.receive('init');
  ask(port);

  await vi.waitFor(() => expect(port.of('done')).toHaveLength(1));
  expect(port.of('delta').map((delta) => delta.text).join('')).toBe('hello');
});

test.each([
  'https://evil.example', 'https://wasl.example', 'android-app://wasl.example/app.evil', 'android-app://evil.example/app.lgtm',
])('ignores a port from %s', (origin) => {
  const link = new EngineLink(new FakeClient(), ORIGINS, { sdk: '1', webview: '2' });
  const port = new FakePort();

  link.accept(offer(origin, port));

  expect(port.sent).toEqual([]);
  expect(port.onmessage).toBeNull();
});

test('a new port takes over, and each question is answered once', async () => {
  const { link, session } = open(says('one'));
  const next = new FakePort();
  next.epoch = 'e2';
  link.accept(offer(ORIGIN, next));
  next.receive('init');
  next.receive('init');
  ask(next);

  await vi.waitFor(() => expect(next.of('done')).toHaveLength(1));
  await settle();
  expect(session.requests).toHaveLength(1);
});

test('a new port stops the answer that was running for the old one', async () => {
  let signal: AbortSignal | undefined;
  const { link, port } = open((request) => {
    signal = request.signal;
    return new Promise(() => undefined);
  });
  port.receive('init');
  ask(port);
  await vi.waitFor(() => expect(signal).toBeDefined());

  link.accept(offer(ORIGIN, new FakePort()));

  expect(signal?.aborted).toBe(true);
});

test('a change of account before the app spoke waits for its init', () => {
  const { client, link } = open();
  const next = new FakePort();
  link.accept(offer(ORIGIN, next));

  expect(() => client.change({ status: 'noWallet' })).not.toThrow();
  expect(next.of('state')).toEqual([]);

  next.receive('init');
  expect(next.of('state')).toMatchObject([{ status: 'noWallet' }]);
});
