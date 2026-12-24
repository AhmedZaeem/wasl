import { afterEach, beforeEach, expect, test, vi } from 'vitest';
import { batchDeltas } from './deltas.ts';

let sent: [number, string][];
const send = (seq: number, text: string) => { sent.push([seq, text]); };

beforeEach(() => {
  sent = [];
  vi.useFakeTimers();
});
afterEach(() => { vi.useRealTimers(); });

test('text waits 32 ms and goes out as one piece', () => {
  const deltas = batchDeltas(send);
  deltas.push('a');
  deltas.push('b');
  vi.advanceTimersByTime(31);
  expect(sent).toEqual([]);

  vi.advanceTimersByTime(1);

  expect(sent).toEqual([[0, 'ab']]);
});

test('pieces are numbered in order', () => {
  const deltas = batchDeltas(send);
  for (const text of ['a', 'b', 'c']) {
    deltas.push(text);
    vi.advanceTimersByTime(32);
  }

  expect(sent).toEqual([[0, 'a'], [1, 'b'], [2, 'c']]);
});

test('a full buffer goes out at once, in pieces within the limit', () => {
  const deltas = batchDeltas(send, 32, 4);

  deltas.push('abcdefghij');

  expect(sent).toEqual([[0, 'abcd'], [1, 'efgh']]);
  expect(deltas.flush()).toBe(2);
  expect(sent.at(-1)).toEqual([2, 'ij']);
});

test('a letter of two code units is never split', () => {
  const deltas = batchDeltas(send, 32, 4);

  deltas.push('abc😀d');
  deltas.flush();

  expect(sent.map(([, text]) => text)).toEqual(['abc', '😀d']);
});

test('flush gives the last number, or -1 when nothing was sent', () => {
  const deltas = batchDeltas(send);
  expect(deltas.flush()).toBe(-1);

  deltas.push('a');

  expect(deltas.flush()).toBe(0);
  expect(deltas.flush()).toBe(0);
  vi.advanceTimersByTime(100);
  expect(sent).toEqual([[0, 'a']]);
});

test('discarded text is never sent', () => {
  const deltas = batchDeltas(send);
  deltas.push('a');

  deltas.discard();
  vi.advanceTimersByTime(100);

  expect(sent).toEqual([]);
});
