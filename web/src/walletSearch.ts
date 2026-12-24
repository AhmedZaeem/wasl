import type { ConnectionState } from '@tensorpass/aiconnect';

const FIRST_WAIT_MS = 1_000;
const LONGEST_WAIT_MS = 15_000;
const SESSION_MS = 5 * 60_000;

export function keepSearching(client: { readonly state: ConnectionState }): () => void {
  let timer: ReturnType<typeof setTimeout> | undefined;

  const lookAfter = (wait: number, left: number): void => {
    if (wait > left) {
      return;
    }
    timer = setTimeout(() => {
      if (client.state.status !== 'noWallet') {
        return;
      }
      document.dispatchEvent(new Event('resume'));
      lookAfter(Math.min(wait * 2, LONGEST_WAIT_MS), left - wait);
    }, wait);
  };

  const onVisibility = (): void => {
    clearTimeout(timer);
    if (document.visibilityState === 'visible') {
      lookAfter(FIRST_WAIT_MS, SESSION_MS);
    }
  };

  document.addEventListener('visibilitychange', onVisibility);
  return () => {
    clearTimeout(timer);
    document.removeEventListener('visibilitychange', onVisibility);
  };
}
