import type { AiConnect, ToolSource } from '@tensorpass/aiconnect';
import { appOriginOf } from './appOrigin.ts';
import { HostLink } from './host.ts';
import type { WaslPort } from './host.ts';
import type { Init } from './messages.ts';
import { describe } from './state.ts';

export type SheetClient = Pick<AiConnect, 'state' | 'walletHost' | 'subscribe'>;

export class SheetLink {
  readonly ready: Promise<Init>;
  private readonly link = new HostLink();
  private readonly client: SheetClient;
  private readonly appOrigin: string;
  private init: Init | null = null;
  private turn = 0;

  readonly tools: ToolSource = {
    listTools: async () => {
      this.turn += 1;
      return this.init?.tools ?? [];
    },
    callTool: (name, args, options) => this.link.request<string>(
      'toolCall',
      { turnId: `s${this.turn}`, callId: options?.callId, name, args },
      options?.signal,
    ),
  };

  constructor(client: SheetClient, host: string) {
    this.client = client;
    this.appOrigin = appOriginOf(host);
    this.ready = new Promise((resolve) => {
      this.link.onInit((init) => {
        this.init = init;
        this.postState();
        resolve(init);
      });
    });
    client.subscribe(() => this.postState());
  }

  accept(event: MessageEvent): void {
    const port = event.ports[0];
    if (port && event.origin === this.appOrigin) {
      this.init = null;
      this.link.attach(port as unknown as WaslPort);
    }
  }

  private postState(): void {
    if (this.init) {
      this.link.post('state', describe(this.client.state, this.client.walletHost));
    }
  }
}
