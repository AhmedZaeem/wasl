import type { ConnectionState } from '@tensorpass/aiconnect';

const CHANNEL = 'wasl.copies';
const FIRST_WAIT_MS = 500;
const LONGEST_WAIT_MS = 15_000;
const SESSION_MS = 5 * 60_000;

interface WalletWatch {
  readonly state: ConnectionState;
  subscribe(listener: (state: ConnectionState) => void): () => void;
}

const hasMetWallet = ({ status }: ConnectionState): boolean => status !== 'checking' && status !== 'noWallet';

const stepLifecycle = (name: 'freeze' | 'resume'): boolean => document.dispatchEvent(new Event(name));

export function keepSearching(client: { readonly state: ConnectionState }): () => void {
  const copies = new BroadcastChannel(CHANNEL);
  let timer: ReturnType<typeof setTimeout> | undefined;

  const lookAfter = (wait: number, left: number): void => {
    if (wait > left) {
      return;
    }
    timer = setTimeout(() => {
      if (client.state.status !== 'noWallet') {
        return;
      }
      copies.postMessage('back');
      stepLifecycle('resume');
      lookAfter(Math.min(wait * 2, LONGEST_WAIT_MS), left - wait);
    }, wait);
  };

  const onVisibility = (): void => {
    clearTimeout(timer);
    if (document.visibilityState === 'visible' && client.state.status === 'noWallet') {
      copies.postMessage('back');
      lookAfter(FIRST_WAIT_MS, SESSION_MS);
    }
  };

  document.addEventListener('visibilitychange', onVisibility);
  return () => {
    clearTimeout(timer);
    copies.close();
    document.removeEventListener('visibilitychange', onVisibility);
  };
}

export function giveWay(client: WalletWatch, onLeft: () => void): () => void {
  const copies = new BroadcastChannel(CHANNEL);
  let isWanted = false;

  const leaveOnceMet = (): void => {
    if (isWanted && hasMetWallet(client.state)) {
      stop();
      stepLifecycle('freeze');
      sessionStorage.clear();
      onLeft();
    }
  };
  const unsubscribe = client.subscribe(leaveOnceMet);
  const stop = (): void => {
    unsubscribe();
    copies.close();
    isWanted = false;
  };

  copies.addEventListener('message', () => {
    isWanted = true;
    leaveOnceMet();
  });
  return stop;
}
