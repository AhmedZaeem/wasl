import type { ChatMessage, ToolDefinition } from '@tensorpass/aiconnect';

export const VERSION = 1;

const KB = 1024;

export const PAGE_LIMITS = {
  ready: 4 * KB,
  state: 8 * KB,
  delta: 8 * KB,
  toolStarted: 32 * KB,
  approvalAsk: 32 * KB,
  toolCall: 32 * KB,
  cancel: KB,
  done: 256 * KB,
  failed: 4 * KB,
  pong: KB,
} as const;

export type PageType = keyof typeof PAGE_LIMITS;
export type RequestType = 'toolCall' | 'approvalAsk';

export interface Init {
  type: 'init';
  model?: string;
  siteKey?: string;
  linkHosts?: string[];
  system?: string;
  tools?: ToolDefinition[];
}

export interface Ask {
  type: 'ask';
  turnId: string;
  system: string;
  history: ChatMessage[];
  userText: string;
  tools: ToolDefinition[];
}

export interface Reply {
  type: 'reply';
  id: number;
  ok: boolean;
  value?: unknown;
  error?: { code: string; message: string };
}

export type HostMessage =
  | Init
  | Ask
  | Reply
  | { type: 'stop'; turnId: string }
  | { type: 'signIn'; account: string }
  | { type: 'cancelSignIn' }
  | { type: 'signOut' }
  | { type: 'ping'; id: number }
  | { type: 'resumed' };
