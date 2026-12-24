import { WalletRequestError } from '@tensorpass/aiconnect';
import { expect, test, vi } from 'vitest';
import { calls, FakeClient, FakeSession, says } from '../test/fakeClient.ts';
import type { Answer } from '../test/fakeClient.ts';
import { FakePort } from '../test/fakePort.ts';
import type { Wire } from '../test/fakePort.ts';
import { startEngine } from './engine.ts';
import { connectHost } from './host.ts';

const LOOK = {
  name: 'look', title: 'Look', description: 'Looks', inputSchema: { type: 'object', properties: {} },
  annotations: { readOnlyHint: true },
};
const NOTE = {
  name: 'note', title: 'Note', description: 'Writes', annotations: { readOnlyHint: false },
  inputSchema: { type: 'object', properties: { text: { type: 'string' } } },
};

async function started(...answers: Answer[]) {
  const port = new FakePort();
  const session = new FakeSession(...answers);
  const client = new FakeClient(session);
  const connecting = connectHost(port, { sdk: '0', webview: '1' });
  port.receive('init', { model: 'm', linkHosts: ['kotlinlang.org'] });
  const { host, init } = await connecting;
  startEngine(host, init, client);
  return { port, session, client };
}

function ask(port: FakePort, fields: object = {}): void {
  port.receive('ask', { turnId: 't1', system: 'Be brief.', history: [], userText: 'hi', tools: [LOOK, NOTE], ...fields });
}

const ended = (port: FakePort): Promise<Wire> => vi.waitFor(() => {
  const last = port.sent.find((message) => message.type === 'done' || message.type === 'failed');
  if (!last) {
    throw new Error('The turn is still open');
  }
  return last;
});

const textOf = (port: FakePort): string => port.of('delta').map((delta) => delta.text).join('');

test('the state goes to the host at once and on every change', async () => {
  const { port, client } = await started();
  expect(port.of('state').at(-1)).toMatchObject({
    status: 'connected', provider: 'OpenRouter', model: 'test', account: 'openrouter',
  });

  client.change({ status: 'signingIn', account: 'openrouter' });

  expect(port.of('state').at(-1)).toMatchObject({ status: 'signingIn', account: 'openrouter' });
});

test('no credential or session leaves with the state', async () => {
  const { port } = await started();

  expect(Object.keys(port.of('state')[0] ?? {}).sort())
    .toEqual(['account', 'epoch', 'model', 'provider', 'status', 'type', 'v']);
});

test.each([
  ['declined', 'sign_in_cancelled'],
  ['expired', 'sign_in_lost'],
  ['failed', 'sign_in_failed'],
] as const)('a sign in that %s reads %s', async (reason, failure) => {
  const { port, client } = await started();

  client.change({ status: 'noWallet', signInFailure: { account: 'openrouter', reason, message: 'secret detail' } });

  expect(port.of('state').at(-1)).toMatchObject({ status: 'noWallet', failure });
  expect(JSON.stringify(port.sent)).not.toContain('secret detail');
});

test('a sign out gives the page where the key is deleted', async () => {
  const { port, client } = await started();

  client.change({ status: 'noWallet', activeKey: { account: 'openrouter', url: 'https://openrouter.ai/keys/x' } });

  expect(port.of('state').at(-1)).toMatchObject({ keyPage: 'https://openrouter.ai/keys/x' });
});

test('deltas arrive in order and done closes the turn', async () => {
  const { port } = await started(says('one ', 'two ', 'three'));

  ask(port);
  const done = await ended(port);

  expect(textOf(port)).toBe('one two three');
  expect(port.of('delta').map((delta) => delta.seq)).toEqual(port.of('delta').map((_, index) => index));
  expect(done).toMatchObject({
    type: 'done', turnId: 't1', lastSeq: port.of('delta').length - 1,
    added: [{ role: 'assistant', content: 'one two three' }],
  });
});

test('the model reads the system, the history and the question', async () => {
  const { port, session } = await started(says('ok'));

  ask(port, { history: [{ role: 'user', content: 'before' }, { role: 'assistant', content: 'answer' }] });
  await ended(port);

  const roles = session.requests[0]?.messages.map((message) => message.role);
  expect(roles).toEqual(['system', 'user', 'assistant', 'user']);
  expect(session.requests[0]?.messages.at(-1)?.content).toBe('hi');
});

test('a read runs without an approval and its result reaches the model', async () => {
  const { port, session } = await started(calls('look', {}), says('seen'));
  port.onSent = (message) => {
    if (message.type === 'toolCall') {
      port.reply(message.id, '{"cash":90}');
    }
  };

  ask(port);
  await ended(port);

  expect(port.of('approvalAsk')).toEqual([]);
  expect(port.of('toolStarted')).toMatchObject([{ turnId: 't1', callId: 'c1', name: 'look', args: {} }]);
  expect(port.of('toolCall')).toMatchObject([{ turnId: 't1', callId: 'c1', name: 'look', args: {} }]);
  expect(session.requests[1]?.messages.at(-1)?.content).toContain('{"cash":90}');
});

test('a write waits for the approval before the call', async () => {
  const { port } = await started(calls('note', { text: 'x' }), says('saved'));

  ask(port);
  const asked = await vi.waitFor(() => port.of('approvalAsk')[0] ?? Promise.reject(new Error('no card')));
  expect(port.of('toolCall')).toEqual([]);
  port.reply(asked.id, 'approve');
  const call = await vi.waitFor(() => port.of('toolCall')[0] ?? Promise.reject(new Error('no call')));
  port.reply(call.id, '"ok"');
  await ended(port);

  expect(textOf(port)).toBe('saved');
});

test('a declined write reaches the model as declined and never runs', async () => {
  const { port, session } = await started(calls('note', { text: 'x' }), says('fine'));
  port.onSent = (message) => {
    if (message.type === 'approvalAsk') {
      port.reply(message.id, 'decline');
    }
  };

  ask(port);
  await ended(port);

  expect(port.of('toolCall')).toEqual([]);
  expect(session.requests[1]?.messages.at(-1)?.content).toContain('declined');
});

test('a tool error of the host reaches the model as an error', async () => {
  const { port, session } = await started(calls('look', {}), says('sorry'));
  port.onSent = (message) => {
    if (message.type === 'toolCall') {
      port.refuse(message.id, 'turn_already_used', 'One decision a turn.');
    }
  };

  ask(port);
  await ended(port);

  expect(session.requests[1]?.messages.at(-1)?.content)
    .toContain('Tool error: turn_already_used: One decision a turn.');
});

test('stop ends the model and drops the text that was not sent yet', async () => {
  let signal: AbortSignal | undefined;
  const { port } = await started((request) => {
    signal = request.signal;
    request.onText?.('half');
    port.receive('stop', { turnId: 't1' });
    return Promise.reject(request.signal?.reason as Error);
  });

  ask(port);
  await vi.waitFor(() => expect(signal).toBeDefined());
  await new Promise((resolve) => { setTimeout(resolve, 60); });

  expect(signal?.aborted).toBe(true);
  expect(port.of('delta')).toEqual([]);
  expect(port.of('done')).toEqual([]);
  expect(port.of('failed')).toEqual([]);
});

test('stop cancels a tool call that waits', async () => {
  const { port } = await started(calls('look', {}));
  ask(port);
  await vi.waitFor(() => expect(port.of('toolCall')).toHaveLength(1));

  port.receive('stop', { turnId: 't1' });

  await vi.waitFor(() => expect(port.of('cancel')).toHaveLength(1));
  expect(port.of('failed')).toEqual([]);
});

test('stop of another turn changes nothing', async () => {
  const { port } = await started(says('ok'));
  ask(port);

  port.receive('stop', { turnId: 't0' });

  expect(await ended(port)).toMatchObject({ type: 'done' });
});

test('a guard stop arrives as guard_stopped', async () => {
  const { port } = await started(says('see https://evil.example/x now'));

  ask(port);

  expect(await ended(port)).toMatchObject({ type: 'failed', turnId: 't1', code: 'guard_stopped' });
});

test('a link of the listed hosts passes the guard', async () => {
  const { port } = await started(says('see https://kotlinlang.org/docs now'));

  ask(port);

  expect(await ended(port)).toMatchObject({ type: 'done' });
});

test('a failure of the account keeps its code', async () => {
  const { port } = await started(() => {
    throw new WalletRequestError('No credit', 402, undefined, 'account_no_credit');
  });

  ask(port);

  expect(await ended(port)).toMatchObject({ type: 'failed', code: 'account_no_credit' });
});

test('an unknown failure reads answer_interrupted', async () => {
  const { port } = await started(() => { throw new Error('boom'); });

  ask(port);

  expect(await ended(port)).toMatchObject({ type: 'failed', code: 'answer_interrupted' });
});

test('a question without a connection fails at once', async () => {
  const { port, client } = await started();
  client.change({ status: 'noWallet' });

  ask(port);

  expect(await ended(port)).toMatchObject({ code: 'site_not_connected' });
});

test('an answer over the message limit fails instead of hanging', async () => {
  const { port } = await started(calls('look', {}), says('ok'));
  port.onSent = (message) => {
    if (message.type === 'toolCall') {
      port.reply(message.id, 'a'.repeat(300_000));
    }
  };

  ask(port);

  expect(await ended(port)).toMatchObject({ type: 'failed', code: 'conversation_too_long' });
});

test('account requests reach the client', async () => {
  const { port, client } = await started();

  port.receive('signIn', { account: 'openrouter' });
  port.receive('cancelSignIn');
  port.receive('signOut');

  expect(client.signIn).toHaveBeenCalledWith('openrouter');
  expect(client.cancelSignIn).toHaveBeenCalledOnce();
  expect(client.signOut).toHaveBeenCalledOnce();
});

test('a sign in the site does not offer reports a failure', async () => {
  const { port, client } = await started();
  client.change({ status: 'noWallet' });
  client.signIn.mockImplementation(() => { throw new Error('no such account'); });

  port.receive('signIn', { account: 'tensorpass' });

  expect(port.of('state').at(-1)).toMatchObject({ status: 'noWallet', failure: 'sign_in_failed' });
});
