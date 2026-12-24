import type { ChatRequest, ChatResponse, ConnectionState, ProviderSession } from '@tensorpass/aiconnect';
import { vi } from 'vitest';
import type { EngineClient } from '../src/engine.ts';

export type Answer = (request: ChatRequest) => Promise<ChatResponse> | ChatResponse;

export const says = (...pieces: string[]): Answer => (request) => {
  pieces.forEach((piece) => request.onText?.(piece));
  return { message: { role: 'assistant', content: pieces.join('') }, finishReason: 'stop', model: 'test' };
};

export const calls = (name: string, args: Record<string, unknown>, id = 'c1'): Answer => () => ({
  message: { role: 'assistant', content: '', toolCalls: [{ id, name, arguments: args }] },
  finishReason: 'toolCalls',
  model: 'test',
});

export class FakeSession implements ProviderSession {
  readonly providerId = 'fake';
  readonly model = 'test';
  readonly requests: ChatRequest[] = [];
  private readonly answers: Answer[];

  constructor(...answers: Answer[]) {
    this.answers = answers;
  }

  async chat(request: ChatRequest): Promise<ChatResponse> {
    this.requests.push({ ...request, messages: [...request.messages] });
    const answer = this.answers.shift();
    if (!answer) {
      throw new Error('No answer is left');
    }
    return answer(request);
  }
}

export class FakeClient implements EngineClient {
  state: ConnectionState;
  readonly signIn = vi.fn(async () => undefined);
  readonly cancelSignIn = vi.fn();
  readonly signOut = vi.fn(async () => undefined);
  private listener: (state: ConnectionState) => void = () => undefined;

  constructor(session?: ProviderSession) {
    this.state = session
      ? { status: 'connected', providerName: 'OpenRouter', model: 'test', account: 'openrouter', session }
      : { status: 'noWallet' };
  }

  subscribe(listener: (state: ConnectionState) => void): () => void {
    this.listener = listener;
    return () => undefined;
  }

  change(state: ConnectionState): void {
    this.state = state;
    this.listener(state);
  }
}
