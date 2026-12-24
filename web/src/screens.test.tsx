import { AiConnect } from '@tensorpass/aiconnect';
import { act } from 'react';
import type { ReactNode } from 'react';
import { createRoot } from 'react-dom/client';
import { beforeEach, expect, test, vi } from 'vitest';
import { FakePort } from '../test/fakePort.ts';
import { EndedScreen, HomeScreen, SheetScreen } from './screens.tsx';
import { SheetLink } from './sheetLink.ts';

const APP = 'android-app://wasl.example';

const show = async (screen: ReactNode): Promise<HTMLElement> => {
  const root = document.createElement('div');
  document.body.replaceChildren(root);
  await act(async () => createRoot(root).render(screen));
  return root;
};

beforeEach(() => {
  vi.stubGlobal('IS_REACT_ACT_ENVIRONMENT', true);
  vi.stubGlobal('fetch', vi.fn(async () => Response.json({})));
  vi.stubGlobal('matchMedia', () => ({ matches: false, addEventListener() {}, removeEventListener() {} }));
  localStorage.clear();
});

test('the sheet waits for the app, then shows the chat', async () => {
  const client = new AiConnect();
  const link = new SheetLink(client, 'wasl.example');
  const root = await show(<SheetScreen client={client} link={link} locale="ar" />);
  expect(root.textContent).toContain('بانتظار التطبيق');
  expect(root.querySelector('textarea')).toBeNull();

  const port = new FakePort();
  await act(async () => {
    link.accept({ origin: APP, ports: [port] } as unknown as MessageEvent);
    port.receive('init', { system: 'You run a crisis.', tools: [] });
  });

  await vi.waitFor(() => expect(root.querySelector('textarea')).not.toBeNull());
  expect(root.textContent).not.toContain('بانتظار التطبيق');
});

test('the home page offers to connect until an account is linked', async () => {
  const client = new AiConnect();
  const root = await show(<HomeScreen client={client} locale="ar" />);
  await act(async () => {
    await vi.waitFor(() => expect(client.state.status).toBe('noWallet'), { timeout: 4000 });
  });

  expect(root.querySelector('button')).not.toBeNull();
  expect(root.textContent).not.toContain('تم، ارجع');
});

test('the home page sends a linked visitor back to the app', async () => {
  const client = new AiConnect();
  vi.spyOn(client, 'state', 'get').mockReturnValue({
    status: 'connected', providerName: 'ChatGPT', model: 'm', session: { providerId: 'p', model: 'm', chat: vi.fn() },
  });

  const root = await show(<HomeScreen client={client} locale="ar" />);

  expect(root.textContent).toContain('تم، ارجع للتطبيق.');
  expect(root.querySelector('a')).toBeNull();
});

test('the way back shows once an account is linked, and never replaces the page', async () => {
  const client = new AiConnect();
  const back = 'wasl-return://dev.wasl.lgtm/back';
  const waiting = await show(<HomeScreen client={client} locale="ar" returnTo={back} />);
  expect(waiting.querySelector(`a[href="${back}"]`)).toBeNull();
  vi.spyOn(client, 'state', 'get').mockReturnValue({
    status: 'connected', providerName: 'ChatGPT', model: 'm', session: { providerId: 'p', model: 'm', chat: vi.fn() },
  });

  const root = await show(<HomeScreen client={client} locale="ar" returnTo={back} />);

  const link = root.querySelector<HTMLAnchorElement>(`a[href="${back}"]`);
  expect(link?.textContent).toBe('ارجع للتطبيق');
  expect(link?.target).toBe('_blank');
  expect(link?.rel).toBe('noopener');
});

test.each([
  ['replaced', 'مفتوحة بمكان تاني'],
  ['gone', 'ارجع للتطبيق'],
  ['stranger', 'ارجع للتطبيق'],
] as const)('a page that ended as %s offers nothing to tap', async (ending, words) => {
  const root = await show(<EndedScreen ending={ending} locale="ar" />);

  expect(root.textContent).toContain(words);
  expect(root.querySelector('button')).toBeNull();
});
