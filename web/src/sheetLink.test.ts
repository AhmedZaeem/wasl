import type { WalletHost } from '@tensorpass/aiconnect';
import { expect, test } from 'vitest';
import { FakeClient, FakeSession } from '../test/fakeClient.ts';
import { FakePort, settle } from '../test/fakePort.ts';
import { appOrigins } from './appOrigins.ts';
import { SheetLink } from './sheetLink.ts';

const LOOK = { name: 'look', description: 'Reads', inputSchema: { type: 'object' } };
const ORIGIN = 'android-app://wasl.example/app.lgtm';
const ORIGINS = appOrigins('wasl.example', ['app.azma', 'app.lgtm']);

class SheetClient extends FakeClient {
  walletHost: WalletHost | null = null;
}

const offer = (origin: string, ...ports: FakePort[]): MessageEvent => (
  { origin, ports, data: '' } as unknown as MessageEvent
);

const open = (client = new SheetClient()): { client: SheetClient; link: SheetLink; port: FakePort } => {
  const link = new SheetLink(client, ORIGINS);
  const port = new FakePort();
  link.accept(offer(ORIGIN, port));
  return { client, link, port };
};

test('waits for the app to speak first', () => {
  const { port } = open();

  expect(port.sent).toEqual([]);
});

test('hands over the first init and answers it with the state', async () => {
  const { link, port } = open(new SheetClient(new FakeSession()));

  port.receive('init', { system: 'You run a crisis.', tools: [LOOK] });

  expect((await link.ready).system).toBe('You run a crisis.');
  expect(port.of('state')).toMatchObject([{ status: 'connected', account: 'openrouter' }]);
});

test.each([
  'https://evil.example', 'https://wasl.example', 'android-app://wasl.example/app.evil', 'android-app://evil.example/app.lgtm',
])('ignores a port from %s', async (origin) => {
  const link = new SheetLink(new SheetClient(), ORIGINS);
  const port = new FakePort();

  link.accept(offer(origin, port));
  port.receive('init', { system: 'x', tools: [LOOK] });
  await settle();

  expect(port.onmessage).toBeNull();
  await expect(link.tools.listTools()).resolves.toEqual([]);
});

test('ignores a message without a port', () => {
  const link = new SheetLink(new SheetClient(), ORIGINS);

  expect(() => link.accept(offer(ORIGIN))).not.toThrow();
});

test('says which wallet answers when the state changes', () => {
  const { client, port } = open();
  port.receive('init', { tools: [] });

  client.walletHost = 'local';
  client.change({
    status: 'connected', providerName: 'ChatGPT', model: 'm', account: undefined, session: new FakeSession(),
  });

  expect(port.of('state').at(-1)).toMatchObject({ status: 'connected', provider: 'ChatGPT', walletHost: 'local' });
});

test('keeps quiet about a state change while no app is linked', () => {
  const client = new SheetClient();
  void new SheetLink(client, ORIGINS);

  expect(() => client.change({ status: 'checking' })).not.toThrow();
});

test('names a new turn for each question', async () => {
  const { link, port } = open();
  port.receive('init', { tools: [LOOK] });
  port.onSent = (message) => {
    if (message.type === 'toolCall') {
      port.reply(message.id, 'fine');
    }
  };

  expect(await link.tools.listTools()).toEqual([LOOK]);
  expect(await link.tools.callTool('look', { a: 1 }, { callId: 'c1' })).toBe('fine');
  await link.tools.callTool('look', {}, { callId: 'c2' });
  await link.tools.listTools();
  await link.tools.callTool('look', {}, { callId: 'c1' });

  expect(port.of('toolCall')).toMatchObject([
    { turnId: 's1', callId: 'c1', name: 'look', args: { a: 1 } },
    { turnId: 's1', callId: 'c2' },
    { turnId: 's2', callId: 'c1' },
  ]);
});

test('declined_sheet_call_tells_model', async () => {
  const { link, port } = open();
  port.receive('init', { tools: [LOOK] });
  port.onSent = (message) => {
    if (message.type === 'toolCall') {
      port.refuse(message.id, 'declined', 'The user said no.');
    }
  };

  await expect(link.tools.callTool('look', {}, { callId: 'c1' })).rejects.toThrow('declined: The user said no.');
});

test('fails a tool call while no app is linked', async () => {
  const link = new SheetLink(new SheetClient(), ORIGINS);

  await expect(link.tools.callTool('look', {}, { callId: 'c1' })).rejects.toThrow('channel_lost');
});

test('links again to a new port, with its tools', async () => {
  const { link, port } = open();
  port.receive('init', { tools: [LOOK] });
  const waiting = link.tools.callTool('look', {}, { callId: 'c1' });

  const next = new FakePort();
  next.epoch = 'e2';
  link.accept(offer(ORIGIN, next));
  await expect(waiting).rejects.toThrow('channel_lost');
  next.receive('init', { tools: [LOOK, { ...LOOK, name: 'tidy' }] });

  expect((await link.tools.listTools()).map((tool) => tool.name)).toEqual(['look', 'tidy']);
  expect(next.of('state')).toHaveLength(1);
});
