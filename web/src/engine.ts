import {
  answeringState, createChatGuard, failureCodeOf, GuardStop, runConversation,
} from '@tensorpass/aiconnect';
import type { AiConnect, ChatMessage, ToolSource } from '@tensorpass/aiconnect';
import { batchDeltas } from './deltas.ts';
import type { Host } from './host.ts';
import type { Ask, HostMessage, Init } from './messages.ts';
import { describe } from './state.ts';

export type EngineClient = Pick<AiConnect, 'state' | 'subscribe' | 'signIn' | 'cancelSignIn' | 'signOut'>;

type WebAccount = Parameters<AiConnect['signIn']>[0];

const MAX_FAILURE_TEXT = 500;

function failureOf(error: unknown): { code: string; message: string } {
  const message = (error instanceof Error ? error.message : String(error)).slice(0, MAX_FAILURE_TEXT);
  if (error instanceof GuardStop) {
    return { code: 'guard_stopped', message };
  }
  return { code: failureCodeOf(error) ?? 'answer_interrupted', message };
}

export interface Engine {
  stop(): void;
  restart(): void;
}

export function startEngine(host: Host, init: Init, client: EngineClient): Engine {
  let running: { turnId: string; stop: AbortController } | null = null;

  const postState = (): void => {
    if (host.isOpen) {
      host.post('state', describe(client.state));
    }
  };

  const answer = async (ask: Ask, signal: AbortSignal): Promise<void> => {
    const { turnId } = ask;
    const connected = answeringState(client.state);
    if (!connected) {
      host.post('failed', { turnId, code: 'site_not_connected', message: 'No account is connected' });
      return;
    }
    const deltas = batchDeltas((seq, text) => host.post('delta', { turnId, seq, text }));
    const tools: ToolSource = {
      listTools: async () => ask.tools,
      callTool: (name, args, options) => (
        host.request<string>('toolCall', { turnId, callId: options?.callId, name, args }, options?.signal)
      ),
    };
    const messages: ChatMessage[] = [
      { role: 'system', content: ask.system },
      ...ask.history,
      { role: 'user', content: ask.userText },
    ];
    let added: ChatMessage[];
    try {
      added = await runConversation({
        session: connected.session,
        messages,
        tools,
        signal,
        guard: createChatGuard({ allowedLinkHosts: init.linkHosts ?? [] }),
        approval: {
          policy: { mode: 'ask' },
          ask: ({ call, signal: cardSignal }) => host.request('approvalAsk', {
            turnId, callId: call.id, name: call.name, args: call.arguments,
          }, cardSignal),
        },
        onText: (text) => deltas.push(text),
        onToolCall: (call) => {
          deltas.flush();
          host.post('toolStarted', { turnId, callId: call.id, name: call.name, args: call.arguments });
        },
      });
    } catch (error) {
      if (signal.aborted) {
        deltas.discard();
        return;
      }
      deltas.flush();
      host.post('failed', { turnId, ...failureOf(error) });
      return;
    }
    const lastSeq = deltas.flush();
    try {
      host.post('done', { turnId, lastSeq, added });
    } catch {
      host.post('failed', { turnId, code: 'conversation_too_long', message: 'The answer is too long to keep' });
    }
  };

  const start = (ask: Ask): void => {
    running?.stop.abort();
    const turn = { turnId: ask.turnId, stop: new AbortController() };
    running = turn;
    void answer(ask, turn.stop.signal).finally(() => {
      if (running === turn) {
        running = null;
      }
    });
  };

  const signIn = async (account: string): Promise<void> => {
    try {
      await client.signIn(account as WebAccount);
    } catch {
      host.post('state', { ...describe(client.state), failure: 'sign_in_failed' });
    }
  };

  const obey = (message: HostMessage): void => {
    switch (message.type) {
      case 'ask':
        start(message);
        break;
      case 'stop':
        if (running?.turnId === message.turnId) {
          running.stop.abort();
        }
        break;
      case 'signIn':
        void signIn(message.account);
        break;
      case 'cancelSignIn':
        client.cancelSignIn();
        break;
      case 'signOut':
        void client.signOut();
        break;
      default:
        break;
    }
  };

  host.on(obey);
  client.subscribe(postState);
  postState();

  const stop = (): void => running?.stop.abort();
  return {
    stop,
    restart: () => {
      stop();
      postState();
    },
  };
}
