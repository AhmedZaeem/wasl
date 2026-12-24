import { PAGE_LIMITS, VERSION } from './messages.ts';
import type { HostMessage, Init, PageType, Reply, RequestType } from './messages.ts';

export interface WaslPort {
  postMessage(message: string): void;
  onmessage: ((event: { data: unknown }) => void) | null;
}

export interface Host {
  readonly isOpen: boolean;
  post(type: PageType, fields: object): void;
  request<T>(type: RequestType, fields: object, signal?: AbortSignal): Promise<T>;
  on(handler: (message: HostMessage) => void): void;
}

interface Waiting {
  resolve(value: unknown): void;
  reject(error: Error): void;
}

const encoder = new TextEncoder();

function readMessage(data: unknown): (HostMessage & { v: unknown; epoch: unknown }) | null {
  if (typeof data !== 'string') {
    return null;
  }
  try {
    const message = JSON.parse(data) as (HostMessage & { v: unknown; epoch: unknown }) | null;
    return message?.v === VERSION && typeof message.epoch === 'string' ? message : null;
  } catch {
    return null;
  }
}

export class HostLink implements Host {
  private port: WaslPort | null = null;
  private epoch: string | null = null;
  private nextId = 1;
  private readonly waiting = new Map<number, Waiting>();
  private readonly handlers: ((message: HostMessage) => void)[] = [];
  private readonly initHandlers: ((init: Init) => void)[] = [];

  get isOpen(): boolean {
    return this.epoch !== null;
  }

  attach(port: WaslPort): void {
    if (this.port) {
      this.port.onmessage = null;
    }
    this.epoch = null;
    this.failWaiting();
    this.port = port;
    port.onmessage = (event) => this.receive(event.data);
  }

  onInit(handler: (init: Init) => void): void {
    this.initHandlers.push(handler);
  }

  on(handler: (message: HostMessage) => void): void {
    this.handlers.push(handler);
  }

  greet(fields: { sdk: string; webview: string }): void {
    this.send('ready', fields);
  }

  post(type: PageType, fields: object): void {
    if (this.epoch === null) {
      throw new Error('channel_lost');
    }
    this.send(type, { epoch: this.epoch, ...fields });
  }

  async request<T>(type: RequestType, fields: object, signal?: AbortSignal): Promise<T> {
    signal?.throwIfAborted();
    const id = this.nextId;
    this.nextId += 1;
    let stop: (() => void) | undefined;
    try {
      return await new Promise<T>((resolve, reject) => {
        this.waiting.set(id, { resolve: resolve as (value: unknown) => void, reject });
        stop = () => {
          this.post('cancel', { id });
          reject(signal?.reason as Error);
        };
        signal?.addEventListener('abort', stop, { once: true });
        this.post(type, { id, ...fields });
      });
    } finally {
      this.waiting.delete(id);
      if (stop) {
        signal?.removeEventListener('abort', stop);
      }
    }
  }

  private send(type: PageType, fields: object): void {
    const message = JSON.stringify({ v: VERSION, type, ...fields });
    if (encoder.encode(message).length > PAGE_LIMITS[type]) {
      throw new Error('message_too_large');
    }
    this.port?.postMessage(message);
  }

  private receive(data: unknown): void {
    const message = readMessage(data);
    if (!message) {
      return;
    }
    if (message.type === 'init') {
      this.failWaiting();
      this.epoch = message.epoch as string;
      this.initHandlers.forEach((handler) => handler(message));
    } else if (message.epoch !== this.epoch) {
      return;
    } else if (message.type === 'reply') {
      this.settle(message);
    } else if (message.type === 'ping') {
      this.post('pong', { id: message.id });
    } else {
      this.handlers.forEach((handler) => handler(message));
    }
  }

  private settle(reply: Reply): void {
    const waiting = this.waiting.get(reply.id);
    if (reply.ok) {
      waiting?.resolve(reply.value);
    } else {
      waiting?.reject(new Error(`${reply.error?.code}: ${reply.error?.message}`));
    }
  }

  private failWaiting(): void {
    this.waiting.forEach((waiting) => waiting.reject(new Error('channel_lost')));
    this.waiting.clear();
  }
}

export function connectHost(
  port: WaslPort,
  about: { sdk: string; webview: string },
): Promise<{ host: Host; init: Init }> {
  const link = new HostLink();
  return new Promise((resolve) => {
    link.onInit((init) => resolve({ host: link, init }));
    link.attach(port);
    link.greet(about);
  });
}
