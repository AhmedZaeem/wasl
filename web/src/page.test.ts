import { expect, test, vi } from 'vitest';
import { FakeClient, FakeSession } from '../test/fakeClient.ts';
import { FakePort, settle } from '../test/fakePort.ts';
import { openEngine, webviewVersion } from './page.ts';

test('greets the app with the SDK and WebView versions', () => {
  const port = new FakePort();

  void openEngine(port, { sdk: '0.1.26', userAgent: 'Mozilla/5.0 (Linux; wv) Chrome/150.0.1.2 Mobile' });

  expect(port.sent).toEqual([{ v: 1, type: 'ready', sdk: '0.1.26', webview: '150.0.1.2' }]);
});

test('says unknown when the browser hides its version', () => {
  expect(webviewVersion('something else')).toBe('unknown');
});

test('builds the client from init, with free answers off', async () => {
  const port = new FakePort();
  const create = vi.fn(() => new FakeClient(new FakeSession()));
  const opened = openEngine(port, { sdk: '0.1.26', userAgent: '', create });

  port.receive('init', { model: 'openai/test', siteKey: 'site' });
  await opened;

  expect(create).toHaveBeenCalledExactlyOnceWith({
    openRouterModel: 'openai/test', siteKey: 'site', freeAnswers: false,
  });
  expect(port.of('state')).toHaveLength(1);
});

test('creates no client before init', async () => {
  const create = vi.fn(() => new FakeClient());

  void openEngine(new FakePort(), { sdk: '0.1.26', userAgent: '', create });
  await settle();

  expect(create).not.toHaveBeenCalled();
});
