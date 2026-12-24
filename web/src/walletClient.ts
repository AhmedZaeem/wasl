import { AiConnect } from '@tensorpass/aiconnect';

export class WalletClient extends AiConnect {
  override get webAccounts(): [] {
    return [];
  }

  override signIn(): Promise<void> {
    return Promise.reject(new Error('wallet_only'));
  }
}
