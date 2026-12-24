import { expect, test, vi } from 'vitest';
import { FakePort, settle } from '../test/fakePort.ts';
import { connectHost, HostLink } from './host.ts';

async function connected() {
  const port = new FakePort();
  const connecting = connectHost(port, { sdk: '0.1.26', webview: '149' });
  port.receive('init', { model: 'm', linkHosts: ['kotlinlang.org'] });
  return { port, ...(await connecting) };
}

test('ready goes first and init answers it', async () => {
  const { port, init } = await connected();

  expect(port.sent).toEqual([{ v: 1, type: 'ready', sdk: '0.1.26', webview: '149' }]);
  expect(init).toMatchObject({ model: 'm', linkHosts: ['kotlinlang.org'] });
});

test('every message carries the version and the epoch', async () => {
  const { port, host } = await connected();

  host.post('state', { status: 'checking' });

  expect(port.sent.at(-1)).toEqual({ v: 1, type: 'state', epoch: 'e1', status: 'checking' });
});

test('a request resolves with the reply of its id', async () => {
  const { port, host } = await connected();
  const first = host.request('toolCall', { name: 'a' });
  const second = host.request('toolCall', { name: 'b' });
  const [a, b] = port.of('toolCall');

  port.reply(b?.id, 'B');
  port.reply(a?.id, 'A');

  expect(await Promise.all([first, second])).toEqual(['A', 'B']);
});

test('a refused request rejects with its code', async () => {
  const { port, host } = await connected();
  const asked = host.request('toolCall', {});

  port.refuse(port.of('toolCall')[0]?.id, 'not_approved', 'Not approved.');

  await expect(asked).rejects.toThrow('not_approved: Not approved.');
});

test('messages of another epoch or version are ignored', async () => {
  const { port, host } = await connected();
  const heard = vi.fn();
  host.on(heard);

  port.receive('stop', { epoch: 'e0' });
  port.receive('stop', { v: 2 });
  port.onmessage?.({ data: 'junk' });
  port.onmessage?.({ data: 7 });
  expect(heard).not.toHaveBeenCalled();

  port.receive('stop', { turnId: 't1' });
  expect(heard).toHaveBeenCalledWith(expect.objectContaining({ type: 'stop', turnId: 't1' }));
});

test('an aborted request tells the host and rejects', async () => {
  const { port, host } = await connected();
  const stop = new AbortController();
  const asked = host.request('toolCall', {}, stop.signal);
  const id = port.of('toolCall')[0]?.id;

  stop.abort();

  await expect(asked).rejects.toMatchObject({ name: 'AbortError' });
  expect(port.of('cancel')).toEqual([{ v: 1, type: 'cancel', epoch: 'e1', id }]);
});

test('a request aborted before it starts sends nothing', async () => {
  const { port, host } = await connected();

  await expect(host.request('toolCall', {}, AbortSignal.abort())).rejects.toMatchObject({ name: 'AbortError' });

  expect(port.of('toolCall')).toEqual([]);
});

test('a message over its limit is refused before it is sent', async () => {
  const { port, host } = await connected();

  expect(() => host.post('delta', { text: 'ع'.repeat(5000) })).toThrow('message_too_large');
  await expect(host.request('toolCall', { args: 'a'.repeat(33_000) })).rejects.toThrow('message_too_large');
  expect(port.sent).toHaveLength(1);
});

test('a new port fails what the old one left open', async () => {
  const link = new HostLink();
  const old = new FakePort();
  const inits = vi.fn();
  link.onInit(inits);
  link.attach(old);
  old.receive('init', { system: 's' });
  const asked = link.request('toolCall', {});

  const next = new FakePort();
  next.epoch = 'e2';
  link.attach(next);

  await expect(asked).rejects.toThrow('channel_lost');
  next.receive('init', { system: 's' });
  link.post('state', { status: 'checking' });
  expect(next.sent.at(-1)?.epoch).toBe('e2');
  expect(inits).toHaveBeenCalledTimes(2);
  old.receive('init', { system: 'late' });
  await settle();
  expect(inits).toHaveBeenCalledTimes(2);
});

test('a request without a channel is refused', async () => {
  await expect(new HostLink().request('toolCall', {})).rejects.toThrow('channel_lost');
});

test('a ping of this epoch gets its pong at once, and nothing else hears it', async () => {
  const { port, host } = await connected();
  const heard = vi.fn();
  host.on(heard);

  port.receive('ping', { id: 7 });
  port.receive('ping', { id: 8, epoch: 'e0' });

  expect(port.of('pong')).toEqual([{ v: 1, type: 'pong', epoch: 'e1', id: 7 }]);
  expect(heard).not.toHaveBeenCalled();
});

test('a ping before init gets no answer', () => {
  const link = new HostLink();
  const port = new FakePort();
  link.attach(port);

  port.receive('ping', { id: 1 });

  expect(port.sent).toEqual([]);
});

test('keeps what it says while the socket is away, and sends it once the app goes on', () => {
  const link = new HostLink();
  const old = new FakePort();
  link.attach(old);
  old.receive('init');

  link.suspend();
  link.post('delta', { seq: 0 });
  link.post('delta', { seq: 1 });
  expect(old.of('delta')).toEqual([]);
  const next = new FakePort();
  link.move(next, { sdk: '1', webview: '2' });
  expect(next.of('delta')).toEqual([]);
  next.receive('resumed');

  expect(next.of('delta').map((delta) => delta.seq)).toEqual([0, 1]);
  link.post('delta', { seq: 2 });
  expect(next.of('delta')).toHaveLength(3);
});

test('drops what it kept when the app starts again', () => {
  const link = new HostLink();
  const old = new FakePort();
  link.attach(old);
  old.receive('init');
  link.suspend();
  link.post('delta', { seq: 0 });
  const next = new FakePort();
  next.epoch = 'e2';

  link.move(next, { sdk: '1', webview: '2' });
  next.receive('init');
  link.post('state', { status: 'checking' });

  expect(next.sent.map((message) => message.type)).toEqual(['ready', 'state']);
});

test('answers a ping that comes before the app says it goes on', () => {
  const link = new HostLink();
  const old = new FakePort();
  link.attach(old);
  old.receive('init');
  link.suspend();
  const next = new FakePort();
  link.move(next, { sdk: '1', webview: '2' });

  next.receive('ping', { id: 4 });
  next.receive('resumed');

  expect(next.of('pong')).toMatchObject([{ id: 4 }]);
});
