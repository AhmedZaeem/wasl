import { execFileSync } from 'node:child_process';

const [adb, serial, only] = process.argv.slice(2) as [string, string, string | undefined];
const ACTIVITY = 'wasl.spike/.SpikeActivity';
const PAGE = 'https://wasl.example/assets/wasl/index.html';
const PORT = 9333;

const shell = (...args: string[]): string => (
  execFileSync(adb, ['-s', serial, ...args], { encoding: 'utf8', timeout: 20_000 }).trim()
);
const sleep = (ms: number): Promise<void> => new Promise((done) => setTimeout(done, ms));
const now = (): string => shell('shell', 'echo $EPOCHREALTIME').slice(0, -3);
let since = now();
const log = (): string[] => (
  shell('logcat', '-d', '-v', 'raw', '-T', since, '-s', 'WaslSpike:I').split('\n').filter((line) => !line.startsWith('---'))
);

async function until<T>(what: string, read: () => T | undefined | false | Promise<T | undefined | false>): Promise<T> {
  for (let tries = 0; tries < 60; tries += 1) {
    const value = await read();
    if (value) {
      return value;
    }
    await sleep(250);
  }
  throw new Error(`Timed out waiting for ${what}`);
}

class Page {
  readonly events: { method: string; params: Record<string, any> }[] = [];
  private readonly socket: WebSocket;
  private readonly waiting = new Map<number, (message: any) => void>();
  private nextId = 1;

  private constructor(socket: WebSocket) {
    this.socket = socket;
    socket.onmessage = (event) => {
      const message = JSON.parse(String(event.data));
      if (message.id) {
        this.waiting.get(message.id)?.(message);
      } else {
        this.events.push(message);
      }
    };
  }

  static async open(): Promise<Page> {
    const pid = await until('the app', () => shell('shell', 'pidof', 'wasl.spike'));
    shell('forward', `tcp:${PORT}`, `localabstract:webview_devtools_remote_${pid}`);
    const address = await until('the page', async () => {
      try {
        const targets = await (await fetch(`http://127.0.0.1:${PORT}/json`)).json() as any[];
        return targets.find((target) => target.url.startsWith(PAGE))?.webSocketDebuggerUrl as string | undefined;
      } catch {
        return undefined;
      }
    });
    const socket = new WebSocket(address);
    await new Promise((done, fail) => {
      socket.onopen = done;
      socket.onerror = fail;
    });
    return new Page(socket);
  }

  send(method: string, params: object = {}): Promise<any> {
    const id = this.nextId;
    this.nextId += 1;
    return new Promise((done) => {
      this.waiting.set(id, done);
      this.socket.send(JSON.stringify({ id, method, params }));
    });
  }

  async run(expression: string): Promise<any> {
    const { result } = await this.send('Runtime.evaluate', { expression, awaitPromise: true, returnByValue: true });
    return result.exceptionDetails ? `threw ${result.exceptionDetails.exception?.description}` : result.result.value;
  }

  close(): void {
    this.socket.close();
  }
}

async function launch(): Promise<Page> {
  shell('shell', 'am', 'force-stop', 'wasl.spike');
  since = now();
  shell('shell', 'am', 'start', '-W', '-n', ACTIVITY);
  const page = await Page.open();
  await until('noWallet', () => log().some((line) => line.startsWith('state NeedsAccount')));
  return page;
}

function show(name: string, evidence: unknown): void {
  console.log(`${name} ${JSON.stringify(evidence, null, 1)}`);
}

async function b1(): Promise<void> {
  const page = await launch();
  show('B1', await page.run(`(async () => ({
    address: location.href,
    secure: isSecureContext,
    crypto: typeof crypto.subtle,
    waslHost: typeof waslHost,
    csp: (await fetch(location.href).catch((error) => String(error))).toString(),
    timing: performance.getEntriesByType('navigation')[0].responseStatus,
    script: performance.getEntriesByType('resource').map((entry) => [entry.name, entry.responseStatus]),
  }))()`));
  page.close();
}

async function b2(): Promise<void> {
  const page = await launch();
  await page.send('Page.enable');
  await page.send('Page.setBypassCSP', { enabled: true });
  await page.send('Page.navigate', { url: PAGE });
  await sleep(2000);
  await page.send('Runtime.enable');
  const address = 'https://openrouter.ai/api/v1/models/count';
  await page.run(`document.body.append(Object.assign(document.createElement('iframe'), { src: '${address}' }))`);
  await sleep(3000);
  const contexts = page.events
    .filter((event) => event.method === 'Runtime.executionContextCreated')
    .map((event) => event.params.context);
  const seen = await Promise.all(contexts.map(async ({ id, origin }) => {
    const { result } = await page.send('Runtime.evaluate', {
      contextId: id, returnByValue: true, expression: '[location.href, self.origin, typeof waslHost].join(" ")',
    });
    return [origin, result?.result?.value];
  }));
  await page.send('Page.navigate', { url: 'https://other.example/' });
  await sleep(1500);
  const refused = await page.run('[location.href, self.origin, typeof waslHost].join(" ")');
  show('B2', { seen, refused });
  page.close();
}

async function b3(): Promise<void> {
  const times: string[] = [];
  for (let run = 0; run < 5; run += 1) {
    const page = await launch();
    times.push(log().find((line) => line.startsWith('state NeedsAccount')) ?? 'none');
    page.close();
  }
  show('B3', { times, settings: await until('settings', () => log().find((line) => line.startsWith('settings'))) });
}

const SPY = `
  const send = waslHost.postMessage.bind(waslHost);
  waslHost.postMessage = () => {};
  window.replies = [];
  window.greet = () => send(JSON.stringify({ v: 1, type: 'ready', sdk: 'forged', webview: '0' }));
  window.forge = (type, fields) => send(JSON.stringify({ v: 1, type, epoch: window.epoch, ...fields }));
  waslHost.addEventListener('message', (event) => {
    const message = JSON.parse(event.data);
    window.epoch = message.epoch;
    window.replies.push(message);
  });
`;

async function hijack(): Promise<Page> {
  const page = await launch();
  await page.run(SPY);
  await page.run('greet()');
  await until('the epoch', () => page.run('window.epoch'));
  return page;
}

async function b7(): Promise<void> {
  const page = await hijack();
  const answer = (id: number) => until(`reply ${id}`, () => page.run(`window.replies.find((reply) => reply.id === ${id})`));
  await page.run('forge("toolCall", { id: 901, turnId: "t9", callId: "c1", name: "write_note", args: {} })');
  const withoutTurn = await answer(901);
  await page.run('forge("state", { status: "connected", provider: "Forged", model: "m", account: "openrouter" })');
  await until('ready', () => log().some((line) => line.startsWith('state Ready')));
  shell('shell', 'am', 'start', '-n', ACTIVITY, '--es', 'ask', 'hello');
  const ask = await until('the question', () => page.run('window.replies.find((reply) => reply.type === "ask")'));
  await page.run(`forge("toolCall", { id: 902, turnId: "${ask.turnId}", callId: "c2", name: "write_note", args: {} })`);
  const insideTurn = await answer(902);
  await sleep(500);
  const turnState = log().filter((line) => line.startsWith('chat ')).at(-1);
  show('B7', { withoutTurn, turn: ask.turnId, turnState, insideTurn, writes: log().filter((line) => line.startsWith('write ran')) });
  page.close();
}

async function request(page: Page, address: string): Promise<unknown> {
  page.events.length = 0;
  const outcome = await page.run(`(async () => {
    const violations = [];
    const listen = (event) => violations.push(event.effectiveDirective + ' ' + event.blockedURI);
    document.addEventListener('securitypolicyviolation', listen);
    const result = await fetch('${address}', { mode: 'no-cors' }).then((r) => 'type ' + r.type, (e) => String(e));
    await new Promise((done) => setTimeout(done, 300));
    document.removeEventListener('securitypolicyviolation', listen);
    return { result, violations };
  })()`);
  await sleep(700);
  const responses = page.events
    .filter((event) => event.method === 'Network.responseReceived' && event.params.response.url.startsWith(address))
    .map((event) => [event.params.response.status, event.params.response.statusText]);
  const failures = page.events
    .filter((event) => event.method === 'Network.loadingFailed')
    .map((event) => event.params.blockedReason ?? event.params.errorText);
  return { address, ...outcome, responses, failures };
}

async function b8(): Promise<void> {
  const page = await launch();
  await page.send('Network.enable');
  const csp = await request(page, 'https://example.com/leak');
  await page.send('Page.enable');
  await page.send('Page.setBypassCSP', { enabled: true });
  await page.send('Page.navigate', { url: PAGE });
  await sleep(2000);
  const gate = await request(page, 'https://example.com/leak');
  const control = await request(page, 'https://openrouter.ai/api/v1/models/count');
  show('B8', { withCsp: csp, withoutCsp: gate, allowedHost: control });
  page.close();
}

async function b9(): Promise<void> {
  const page = await hijack();
  await page.run('forge("state", { status: "connected", provider: "Forged", model: "m", account: "openrouter" })');
  await until('ready', () => log().some((line) => line.startsWith('state Ready')));
  shell('shell', 'am', 'start', '-n', ACTIVITY, '--es', 'ask', 'keep-this-question');
  await until('the question', () => log().some((line) => line.startsWith('chat answering=true')));
  const pid = shell('shell', 'pidof', 'wasl.spike');
  const before = log().filter((line) => line.startsWith('chat ')).at(-1);
  const mark = log().length;
  void page.send('Page.crash');
  await until('a new page', () => log().slice(mark).some((line) => line.startsWith('state NeedsAccount')));
  shell('shell', 'uiautomator', 'dump', '/data/local/tmp/wasl.xml');
  const screen = [...shell('shell', 'cat', '/data/local/tmp/wasl.xml').matchAll(/text="([^"]+)"/g)].map((hit) => hit[1]);
  shell('shell', 'rm', '/data/local/tmp/wasl.xml');
  show('B9', { before, sameProcess: pid === shell('shell', 'pidof', 'wasl.spike'), log: log().slice(mark), screen });
}

const checks: Record<string, () => Promise<void>> = { B1: b1, B2: b2, B3: b3, B7: b7, B8: b8, B9: b9 };

for (const [name, check] of Object.entries(checks)) {
  if (only && only !== name) {
    continue;
  }
  try {
    await check();
  } catch (error) {
    show(`${name} error`, { error: String(error), log: log().slice(-8) });
  }
}
shell('forward', '--remove', `tcp:${PORT}`);
process.exit(0);
