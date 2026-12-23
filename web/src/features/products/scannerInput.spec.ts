import { describe, expect, it, vi } from 'vitest';
import { scannerInput } from './scannerInput';

/** Sends keys `gap` milliseconds apart; returns what each one was. */
function listen() {
  const scanned = vi.fn<(code: string, before: number, target: EventTarget | null) => void>();
  let state = 0;
  let now = 0;
  const notice = scannerInput({ before: () => state, scanned });
  return { scanned, send(keys: readonly string[], gap: number, init: KeyboardEventInit = {}) {
    return keys.map((key) => {
      now += gap;
      const event = new KeyboardEvent('keydown', { key, ...init });
      Object.defineProperty(event, 'timeStamp', { value: now });
      const kind = notice(event);
      state += 1; // the character arrived in a field
      return kind;
    });
  } };
}

describe('a hand scanner (W04.4, FM-P-4)', () => {
  it('W04.4: fast characters and Enter are a scan, with the state before the first of them', () => {
    const { send, scanned } = listen();
    expect(send([...'40000001', 'Enter'], 10)).toEqual([undefined, ...Array<string>(7).fill('character'), 'scanned']);
    expect(scanned).toHaveBeenCalledExactlyOnceWith('40000001', 0, null);
    send(['Shift', 'M', 'I', 'L', 'K', '-', '2', 'Enter'], 10);
    expect(scanned).toHaveBeenLastCalledWith('MILK-2', 10, null);
  });

  it('W04.4: what was typed slowly before is no part of the scan', () => {
    const { send, scanned } = listen();
    send(['1', '2'], 200);
    send(['4'], 200);
    send([...'0000001', 'Enter'], 10);
    expect(scanned).toHaveBeenCalledExactlyOnceWith('40000001', 2, null);
  });

  it('W04.4: typing by hand, few characters, a held key, shortcuts and a late Enter are none', () => {
    const { send, scanned } = listen();
    send([...'40000001', 'Enter'], 100);
    send([...'12345', 'Enter'], 10);
    send([...'00000000'], 30, { repeat: true });
    send(['Enter'], 30);
    send([...'vvvvvvvv', 'Enter'], 10, { ctrlKey: true });
    send([...'1234', 'Backspace', ...'5678', 'Enter'], 10);
    send([...'40000001'], 10);
    send(['Enter'], 500);
    expect(scanned).not.toHaveBeenCalled();
  });
});
