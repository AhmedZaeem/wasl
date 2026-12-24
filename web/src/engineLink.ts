import { appOriginOf } from './appOrigin.ts';
import { startEngine } from './engine.ts';
import type { Engine, EngineClient } from './engine.ts';
import { HostLink } from './host.ts';
import type { WaslPort } from './host.ts';

export class EngineLink {
  private readonly link = new HostLink();
  private readonly appOrigin: string;
  private readonly about: { sdk: string; webview: string };
  private engine: Engine | null = null;

  constructor(client: EngineClient, host: string, about: { sdk: string; webview: string }) {
    this.appOrigin = appOriginOf(host);
    this.about = about;
    this.link.onInit((init) => {
      if (this.engine) {
        this.engine.restart();
      } else {
        this.engine = startEngine(this.link, init, client);
      }
    });
  }

  accept(event: MessageEvent): void {
    const port = event.ports[0];
    if (port && event.origin === this.appOrigin) {
      this.connect(port as unknown as WaslPort);
    }
  }

  connect(port: WaslPort): void {
    this.end();
    this.link.attach(port);
    this.link.greet(this.about);
  }

  resume(port: WaslPort): void {
    this.link.move(port, this.about);
  }

  lost(): void {
    this.link.suspend();
  }

  end(): void {
    this.engine?.stop();
  }
}
