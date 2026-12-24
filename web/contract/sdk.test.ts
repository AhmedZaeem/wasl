import * as sdk from '@tensorpass/aiconnect';
import { AiConnect } from '@tensorpass/aiconnect';
import type { AiConnectOptions, ChatRequest, ConnectionState } from '@tensorpass/aiconnect';
import * as react from '@tensorpass/aiconnect-react';
import { LOCAL_CONNECT_SOURCES } from '@tensorpass/aiconnect/local-connection';
import { beforeEach, expect, test, vi } from 'vitest';
import { startEngine } from '../src/engine.ts';
import { connectHost } from '../src/host.ts';
import { calls, FakeClient, FakeSession, says } from '../test/fakeClient.ts';
import type { Answer } from '../test/fakeClient.ts';
import { FakePort } from '../test/fakePort.ts';

const PAGE = 'https://wasl.example/assets/wasl/index.html';
const WEBVIEW = 'Mozilla/5.0 (Linux; Android 15; Pixel 8; wv) AppleWebKit/537.36 (KHTML, like Gecko) '
  + 'Version/4.0 Chrome/150.0.0.0 Mobile Safari/537.36';
const ALLOWED_HOSTS = ['openrouter.ai', 'plan.tensorpass.app'];

const fetched: URL[] = [];

const answerOf = (url: URL): Response => {
  if (url.pathname === '/api/v1/auth/keys') {
    return Response.json({ key: 'sk-or-test' });
  }
  if (url.pathname.startsWith('/api/v1/models/')) {
    return Response.json({ data: { architecture: { input_modalities: ['text'] } } });
  }
  return new Response('{}', { status: 404 });
};

const openPage = (address: string): { assign: ReturnType<typeof vi.fn<(url: string) => void>> } => {
  const url = new URL(address);
  const assign = vi.fn<(next: string) => void>();
  vi.stubGlobal('location', {
    href: url.href, origin: url.origin, host: url.host, hostname: url.hostname,
    protocol: url.protocol, pathname: url.pathname, search: url.search, hash: url.hash, assign,
  });
  return { assign };
};

const connect = (options: AiConnectOptions = {}): AiConnect => (
  new AiConnect({ openRouterModel: 'openai/test', freeAnswers: false, ...options })
);

const stateOf = (client: AiConnect, status: ConnectionState['status']): Promise<void> => (
  vi.waitFor(() => expect(client.state.status).toBe(status), { timeout: 4000 })
);

beforeEach(() => {
  fetched.length = 0;
  localStorage.clear();
  sessionStorage.clear();
  vi.spyOn(navigator, 'userAgent', 'get').mockReturnValue(WEBVIEW);
  vi.spyOn(window, 'open').mockReturnValue(null);
  vi.stubGlobal('fetch', vi.fn(async (input: RequestInfo | URL) => {
    const url = new URL(input instanceof Request ? input.url : input);
    fetched.push(url);
    return answerOf(url);
  }));
  Object.defineProperty(navigator, 'sendBeacon', {
    configurable: true,
    value: (address: string) => {
      fetched.push(new URL(address));
      return true;
    },
  });
  openPage(PAGE);
});

test('exports_we_use_exist', () => {
  for (const name of [
    'runConversation', 'createChatGuard', 'GuardStop', 'failureCodeOf', 'answeringState', 'toolError', 'finishSignIn',
  ] as const) {
    expect(sdk[name], name).toBeTypeOf('function');
  }
  for (const name of ['signIn', 'cancelSignIn', 'signOut', 'subscribe'] as const) {
    expect(AiConnect.prototype[name], name).toBeTypeOf('function');
  }
  expect(react.AiConnectProvider).toBeTypeOf('function');
  expect(react.AiChatInline).toBeTypeOf('function');
  expect(react.ConnectButton).toBeTypeOf('function');
  expect(LOCAL_CONNECT_SOURCES).toHaveLength(10);
});

test('android_webview_state_is_noWallet', async () => {
  const client = connect();

  await stateOf(client, 'noWallet');
  expect(client.webAccounts).toEqual(['openrouter']);
});

test('sign_in_navigates_to_allowed_url', async () => {
  const { assign } = openPage(PAGE);

  await connect().signIn('openrouter');

  const url = new URL(assign.mock.calls[0]?.[0] ?? '');
  expect(url.origin + url.pathname).toBe('https://openrouter.ai/auth');
  expect(url.searchParams.get('code_challenge_method')).toBe('S256');
  expect(url.searchParams.get('code_challenge')).toMatch(/^[\w-]{43}$/);
  expect(url.searchParams.get('callback_url')).toBe(PAGE);
});

test('plan_sign_in_navigates_to_allowed_url', async () => {
  const { assign } = openPage(PAGE);

  await connect({ siteKey: 'site-plan' }).signIn('tensorpass');

  const url = new URL(assign.mock.calls[0]?.[0] ?? '');
  expect(url.origin + url.pathname).toBe('https://plan.tensorpass.app/signin');
  expect(url.searchParams.get('code_challenge_method')).toBe('S256');
  expect(url.searchParams.get('redirect_uri')).toBe(PAGE);
});

test('callback_finishes_sign_in', async () => {
  const { assign } = openPage(PAGE);
  await connect().signIn('openrouter');
  const state = new URL(assign.mock.calls[0]?.[0] ?? '').searchParams.get('state');

  openPage(`${PAGE}?code=one-time&state=${state}`);
  const client = connect();

  await stateOf(client, 'connected');
  expect(client.state).toMatchObject({ account: 'openrouter', model: 'openai/test' });
});

test('callback_with_another_state_signs_nobody_in', async () => {
  await connect().signIn('openrouter');

  openPage(`${PAGE}?code=planted&state=other`);
  const client = connect();

  await stateOf(client, 'noWallet');
  expect(fetched.filter((url) => url.pathname === '/api/v1/auth/keys')).toEqual([]);
});

const TOOLS = [
  { name: 'look', description: 'Reads', inputSchema: { type: 'object' }, annotations: { readOnlyHint: true } },
  { name: 'tidy', description: 'Writes', inputSchema: { type: 'object' } },
  { name: 'commit', description: 'Writes', inputSchema: { type: 'object' }, annotations: { destructiveHint: true } },
];

const converse = async (
  decision: 'approve' | 'decline',
  answers: Answer[],
  userText = 'go',
): Promise<{ port: FakePort; requests: ChatRequest[] }> => {
  const port = new FakePort();
  const session = new FakeSession(...answers);
  const linked = connectHost(port, { sdk: '0.1.26', webview: '150' });
  port.receive('init', { model: 'openai/test' });
  const { host, init } = await linked;
  startEngine(host, init, new FakeClient(session));
  port.onSent = (message) => {
    if (message.type === 'approvalAsk') {
      port.reply(message.id, decision);
    } else if (message.type === 'toolCall') {
      port.reply(message.id, 'fine');
    }
  };
  port.receive('ask', { turnId: 't1', system: 'You run a crisis.', history: [], userText, tools: TOOLS });
  await vi.waitFor(() => expect(port.of('done').length + port.of('failed').length).toBe(1));
  return { port, requests: session.requests };
};

test.each(['tidy', 'commit'])('silent_write_and_write_reach_ask: %s', async (name) => {
  const { port } = await converse('approve', [calls(name, {}), says('ok')]);

  expect(port.of('approvalAsk')).toHaveLength(1);
  expect(port.of('toolCall')).toHaveLength(1);
});

test('read_runs_without_ask', async () => {
  const { port } = await converse('decline', [calls('look', {}), says('ok')]);

  expect(port.of('approvalAsk')).toEqual([]);
  expect(port.of('toolCall')).toHaveLength(1);
});

test('decline_never_calls_tool', async () => {
  const { port, requests } = await converse('decline', [calls('commit', {}), says('ok')]);

  expect(port.of('approvalAsk')).toHaveLength(1);
  expect(port.of('toolCall')).toEqual([]);
  expect(requests).toHaveLength(2);
});

test('args_match_between_ask_and_call', async () => {
  const args = { nested: { b: [1, 2.5, null], a: 'نص 🙂' }, zero: 0, flag: false, empty: {} };

  const { port } = await converse('approve', [calls('commit', args), says('ok')]);

  const asked = port.of('approvalAsk')[0];
  const called = port.of('toolCall')[0];
  expect(asked?.args).toEqual(args);
  expect(called?.args).toEqual(args);
  expect(called?.callId).toBe(asked?.callId);
  expect(called?.name).toBe(asked?.name);
});

test('only_known_hosts_are_fetched', async () => {
  const { assign } = openPage(PAGE);
  const first = connect({ siteKey: 'site-test' });
  await stateOf(first, 'noWallet');
  await first.signIn('openrouter');
  const state = new URL(assign.mock.calls[0]?.[0] ?? '').searchParams.get('state');
  openPage(`${PAGE}?code=one-time&state=${state}`);
  const client = connect({ siteKey: 'site-test' });
  await stateOf(client, 'connected');
  const answering = sdk.answeringState(client.state);
  await answering?.session.chat({ messages: [{ role: 'user', content: 'hi' }] }).catch(() => undefined);
  await client.signOut();

  const paths = fetched.map((url) => url.pathname);
  expect(paths).toContain('/api/v1/chat/completions');
  expect(paths).toContain('/_plan/explore/seen');
  expect([...new Set(fetched.map((url) => url.host))].filter((host) => !ALLOWED_HOSTS.includes(host))).toEqual([]);
});

test('question_over_2000_is_guard_stop', async () => {
  const { port, requests } = await converse('approve', [says('ok')], 'x'.repeat(2001));

  expect(port.of('failed')[0]).toMatchObject({ code: 'guard_stopped' });
  expect(requests).toEqual([]);
});
