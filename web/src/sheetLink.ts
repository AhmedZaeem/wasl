import type { AiConnect, ToolSource } from '@tensorpass/aiconnect';
import { HostLink } from './host.ts';
import type { WaslPort } from './host.ts';
import type { Init } from './messages.ts';
import { describe } from './state.ts';

export type SheetClient = Pick<AiConnect, 'state' | 'walletHost' | 'subscribe'>;

export class SheetLink {
  readonly ready: Promise<Init>;
  private readonly link = new HostLink();
  private readonly client: SheetClient;
  private readonly origins: readonly string[];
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

  constructor(client: SheetClient, origins: readonly string[]) {
    this.client = client;
    this.origins = origins;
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
    if (port && this.origins.includes(event.origin)) {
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
