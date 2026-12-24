import type { WaslPort } from '../src/host.ts';

export type Wire = Record<string, unknown> & { type: string; id?: number };

export class FakePort implements WaslPort {
  onmessage: ((event: { data: unknown }) => void) | null = null;
  readonly sent: Wire[] = [];
  epoch = 'e1';
  onSent: (message: Wire) => void = () => undefined;

  postMessage(message: string): void {
    const wire = JSON.parse(message) as Wire;
    this.sent.push(wire);
    this.onSent(wire);
  }

  receive(type: string, fields: object = {}): void {
    this.onmessage?.({ data: JSON.stringify({ v: 1, type, epoch: this.epoch, ...fields }) });
  }

  reply(id: number | undefined, value: unknown): void {
    this.receive('reply', { id, ok: true, value });
  }

  refuse(id: number | undefined, code: string, message = 'no'): void {
    this.receive('reply', { id, ok: false, error: { code, message } });
  }

  of(type: string): Wire[] {
    return this.sent.filter((message) => message.type === type);
  }
}

export const settle = (): Promise<void> => new Promise((resolve) => { setTimeout(resolve, 0); });
