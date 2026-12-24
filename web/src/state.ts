import type { ConnectionState, WalletHost } from '@tensorpass/aiconnect';

const SIGN_IN_FAILURES = {
  declined: 'sign_in_cancelled',
  expired: 'sign_in_lost',
  failed: 'sign_in_failed',
} as const;

export interface StateFields {
  status: ConnectionState['status'];
  provider?: string;
  model?: string;
  account?: string;
  failure?: string;
  keyPage?: string;
  walletHost?: string;
}

export function describe(state: ConnectionState, walletHost: WalletHost | null = null): StateFields {
  switch (state.status) {
    case 'connected':
      return {
        status: state.status,
        provider: state.providerName,
        model: state.model,
        account: state.account,
        walletHost: walletHost ?? undefined,
      };
    case 'signingIn':
      return { status: state.status, account: state.account };
    case 'noWallet':
      return {
        status: state.status,
        failure: state.signInFailure && SIGN_IN_FAILURES[state.signInFailure.reason],
        keyPage: state.activeKey?.url,
      };
    case 'error':
      return { status: state.status, failure: state.code ?? 'wallet_error' };
    default:
      return { status: state.status };
  }
}
