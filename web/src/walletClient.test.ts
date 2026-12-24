import { expect, test, vi } from 'vitest';
import { WalletClient } from './walletClient.ts';

test('offers no web account', () => {
  expect(new WalletClient().webAccounts).toEqual([]);
});

test('refuses a web sign-in and keeps nothing', async () => {
  const open = vi.spyOn(window, 'open');

  await expect(new WalletClient().signIn()).rejects.toThrow('wallet_only');

  expect(open).not.toHaveBeenCalled();
  expect(localStorage).toHaveLength(0);
});
