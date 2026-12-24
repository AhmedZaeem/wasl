export interface Deltas {
  push(text: string): void;
  flush(): number;
  discard(): void;
}

function pieceLength(text: string, maxChars: number): number {
  const last = text.charCodeAt(maxChars - 1);
  const splitsPair = last >= 0xd800 && last <= 0xdbff && text.length > maxChars;
  return splitsPair && maxChars > 1 ? maxChars - 1 : maxChars;
}

export function batchDeltas(
  send: (seq: number, text: string) => void,
  everyMs = 32,
  maxChars = 2048,
): Deltas {
  let waiting = '';
  let nextSeq = 0;
  let timer: ReturnType<typeof setTimeout> | undefined;

  const sendPiece = (length: number): void => {
    const piece = waiting.slice(0, length);
    waiting = waiting.slice(length);
    send(nextSeq, piece);
    nextSeq += 1;
  };
  const stopTimer = (): void => {
    clearTimeout(timer);
    timer = undefined;
  };
  const flush = (): number => {
    stopTimer();
    while (waiting) {
      sendPiece(pieceLength(waiting, maxChars));
    }
    return nextSeq - 1;
  };

  return {
    push(text) {
      waiting += text;
      while (waiting.length >= maxChars) {
        sendPiece(pieceLength(waiting, maxChars));
      }
      if (waiting && timer === undefined) {
        timer = setTimeout(flush, everyMs);
      }
    },
    flush,
    discard() {
      stopTimer();
      waiting = '';
    },
  };
}
