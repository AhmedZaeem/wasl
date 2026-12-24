import { expect, test, vi } from 'vitest';
import { calls, FakeClient, FakeSession, says } from '../test/fakeClient.ts';
import type { Answer } from '../test/fakeClient.ts';
import { FakePort, settle } from '../test/fakePort.ts';
import { EngineLink } from './engineLink.ts';

const HOST = 'wasl.example';
const APP = 'android-app://wasl.example';

const ADD = { name: 'add', description: 'Adds', inputSchema: { type: 'object' } };

const offer = (origin: string, port: FakePort): MessageEvent => (
  { origin, ports: [port], data: '' } as unknown as MessageEvent
);

function open(...answers: Answer[]) {
  const session = new FakeSession(...answers);
  const client = new FakeClient(session);
  const link = new EngineLink(client, HOST, { sdk: '1', webview: '2' });
  const port = new FakePort();
  link.accept(offer(APP, port));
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
  'https://evil.example', 'https://wasl.example', 'android-app://evil.example', 'android-app://wasl.example.evil', 'null',
])('ignores a port from %s', (origin) => {
  const link = new EngineLink(new FakeClient(), HOST, { sdk: '1', webview: '2' });
  const port = new FakePort();

  link.accept(offer(origin, port));

  expect(port.sent).toEqual([]);
  expect(port.onmessage).toBeNull();
});

test('a new port takes over, and each question is answered once', async () => {
  const { link, session } = open(says('one'));
  const next = new FakePort();
  next.epoch = 'e2';
  link.accept(offer(APP, next));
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

  link.accept(offer(APP, new FakePort()));

  expect(signal?.aborted).toBe(true);
});

test('a change of account before the app spoke waits for its init', () => {
  const { client, link } = open();
  const next = new FakePort();
  link.accept(offer(APP, next));

  expect(() => client.change({ status: 'noWallet' })).not.toThrow();
  expect(next.of('state')).toEqual([]);

  next.receive('init');
  expect(next.of('state')).toMatchObject([{ status: 'noWallet' }]);
});

test('a ping while a tool waits is answered, and the answer goes on', async () => {
  const { port } = open(calls('add', {}), says('done'));
  port.receive('init');
  port.receive('ask', { turnId: 't1', system: 's', history: [], userText: 'hi', tools: [ADD] });
  await vi.waitFor(() => expect(port.of('approvalAsk')).toHaveLength(1));

  port.receive('ping', { id: 3 });

  expect(port.of('pong')).toMatchObject([{ id: 3 }]);
  port.reply(port.of('approvalAsk')[0]?.id, 'approve');
  await vi.waitFor(() => expect(port.of('toolCall')).toHaveLength(1));
});

test('a new socket goes on with the answer that waits', async () => {
  const { link, port, session } = open(calls('add', {}), says('done'));
  port.receive('init');
  port.receive('ask', { turnId: 't1', system: 's', history: [], userText: 'hi', tools: [ADD] });
  await vi.waitFor(() => expect(port.of('approvalAsk')).toHaveLength(1));

  link.lost();
  const next = new FakePort();
  link.resume(next);
  expect(next.sent).toEqual([{ v: 1, type: 'ready', sdk: '1', webview: '2', epoch: 'e1' }]);
  next.receive('resumed');
  next.reply(port.of('approvalAsk')[0]?.id, 'approve');

  await vi.waitFor(() => expect(next.of('toolCall')).toHaveLength(1));
  next.reply(next.of('toolCall')[0]?.id, 'ok');
  await vi.waitFor(() => expect(next.of('done')).toHaveLength(1));
  expect(session.requests).toHaveLength(2);
});

test('an app that forgot the page starts it again', async () => {
  let signal: AbortSignal | undefined;
  const { link, port } = open((request) => {
    signal = request.signal;
    return new Promise(() => undefined);
  });
  port.receive('init');
  ask(port);
  await vi.waitFor(() => expect(signal).toBeDefined());
  link.lost();
  const next = new FakePort();
  next.epoch = 'e2';

  link.resume(next);
  next.receive('init');

  expect(signal?.aborted).toBe(true);
  expect(next.of('state').map((state) => state.epoch)).toEqual(['e2']);
});

test('a port that needs no origin check is greeted, and its end stops the answer', async () => {
  let signal: AbortSignal | undefined;
  const session = new FakeSession((request) => {
    signal = request.signal;
    return new Promise(() => undefined);
  });
  const link = new EngineLink(new FakeClient(session), HOST, { sdk: '1', webview: '2' });
  const port = new FakePort();
  link.connect(port);
  expect(port.of('ready')).toHaveLength(1);
  port.receive('init');
  ask(port);
  await vi.waitFor(() => expect(signal).toBeDefined());

  link.end();

  expect(signal?.aborted).toBe(true);
});
