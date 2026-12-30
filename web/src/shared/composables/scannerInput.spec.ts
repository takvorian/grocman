import { describe, expect, it, vi } from 'vitest';
import { contentOf, putBack, scannerInput, wouldPress, type InputContent, type ScannerKey } from './scannerInput';

/** Sends keys `gap` milliseconds apart; returns what each one was. */
function listen() {
  const scanned = vi.fn<(code: string, before: number) => void>();
  let state = 0;
  let now = 0;
  let blocked = false;
  const dropped = vi.fn<(code: string) => void>();
  const notice = scannerInput({ before: () => state, scanned, isBlocked: () => blocked, dropped });
  return { scanned, dropped, block: (next: boolean) => {
    blocked = next;
  }, wait: (milliseconds: number) => {
    now += milliseconds;
  }, send(keys: readonly string[], gap = 10, init: KeyboardEventInit = {}, target: EventTarget | null = null) {
    return keys.map((key) => {
      now += gap;
      const event = new KeyboardEvent('keydown', { key, ...init });
      Object.defineProperty(event, 'timeStamp', { value: now });
      Object.defineProperty(event, 'target', { value: target });
      const kind = notice(event);
      state += 1; // the character arrived in a field
      return kind;
    });
  } };
}

describe('what a scan leaves behind (W04.4)', () => {
  const element = (tag: string, type?: string): HTMLElement => Object.assign(document.createElement(tag),
    type === undefined ? {} : { type });

  it.each<[string, HTMLElement, string, ScannerKey, boolean]>([
    ['Enter of a scan in a field', element('input'), 'Enter', 'scanned', true],
    ['a space on a button', element('button'), ' ', 'following', true],
    ['a space on a link', element('a'), ' ', 'following', true],
    ['Enter on a link', element('a'), 'Enter', 'following', true],
    ['a space on a check box', element('input', 'checkbox'), ' ', 'following', true],
    ['a space in a date (it opens the calendar)', element('input', 'date'), ' ', 'following', true],
    ['a space in a field', element('input'), ' ', 'following', false],
    ['a space in a list', element('select'), ' ', 'following', false],
    ['another character on a button', element('button'), 'a', 'following', false],
    ['a space pressed by hand', element('button'), ' ', undefined, false],
  ])('W04.4, W27.1: %s', (_what, target, key, kind, expected) => {
    const event = new KeyboardEvent('keydown', { key });
    Object.defineProperty(event, 'target', { value: target });
    expect(wouldPress(kind, event)).toBe(expected);
  });

  it.each([[true, 1], [false, 0]])('W04.4, W27.1: an empty date field with a part of a date (%s) is emptied again', (badInput, times) => {
    const field = element('input', 'date') as HTMLInputElement;
    const before = contentOf(field) as InputContent;
    Object.defineProperty(field, 'validity', { value: { badInput } }); // jsdom has no dates typed in part
    const emptied = vi.spyOn(field, 'value', 'set');
    const told = vi.fn();
    field.addEventListener('input', told);
    putBack(before);
    expect(emptied.mock.calls).toEqual(Array(times).fill(['']));
    expect(told).toHaveBeenCalledTimes(times); // the form follows
  });
});

describe('a hand scanner (W04.4, FM-P-4)', () => {
  it('W04.4: fast characters and Enter are a scan, with the state before the first of them', () => {
    const { send, scanned, wait } = listen();
    expect(send([...'40000001', 'Enter'])).toEqual([undefined, undefined, ...Array<string>(6).fill('following'), 'scanned']);
    expect(scanned).toHaveBeenCalledExactlyOnceWith('40000001', 0);
    wait(1000);
    send(['Shift', 'M', 'I', 'L', 'K', '-', '2', 'Enter']);
    expect(scanned).toHaveBeenLastCalledWith('MILK-2', 10);
  });

  it.each([['after the 4th key', 4], ['before the last key', 12], ['before Enter', 13]])(
    'W04.4, FM-P-4: a scan that stalls %s is no scan, nor is the rest of it', (_where, at) => {
      for (const stall of [51, 70, 300, 480]) {
        const { send, scanned, wait } = listen();
        const keys = [...'4001111111116', 'Enter'];
        send(keys.slice(0, at), 5);
        wait(stall);
        expect(send(keys.slice(at), 5).at(-1)).toBe('following');
        expect(scanned).not.toHaveBeenCalled();
      }
    });

  it('W04.4, W19.5: a whole scan of which a part was blocked is told as dropped; typing and a scan that stalls are not', () => {
    const { send, scanned, dropped, block, wait } = listen();
    block(true);
    send([...'40000001', 'Enter']);
    expect(dropped).toHaveBeenCalledExactlyOnceWith('40000001');
    send([...'500', 'Enter'], 120); // typed by hand
    wait(1000);
    send([...'4000']);
    wait(100);
    send([...'0002', 'Enter']);
    expect(dropped).toHaveBeenCalledTimes(1);
    wait(1000);
    block(false);
    send([...'4000']);
    block(true);
    send([...'00']);
    block(false);
    expect(send([...'03', 'Enter']).at(-1)).toBe('blocked');
    expect(dropped.mock.calls.map(([code]) => code)).toEqual(['40000001', '40000003']);
    expect(scanned).not.toHaveBeenCalled();
  });

  it('W04.4: a scan shortly after another key is none; after a quiet moment it is one', () => {
    const { send, scanned, wait } = listen();
    send(['1', '2'], 200);
    wait(200);
    send([...'40000001', 'Enter']);
    expect(scanned).not.toHaveBeenCalled();
    send(['Tab']);
    wait(200);
    send([...'40000001', 'Enter']);
    expect(scanned).not.toHaveBeenCalled();
    wait(600);
    send([...'40000002', 'Enter']);
    expect(scanned).toHaveBeenCalledExactlyOnceWith('40000002', expect.any(Number));
  });

  it('W04.4, W27.1: right after a whole scan the next one may follow, also behind a second Enter', () => {
    const { send, scanned, wait } = listen();
    send([...'40000001', 'Enter']);
    wait(20);
    send([...'40000002', 'Enter', 'Enter']);
    wait(290);
    expect(send([...'40000003', 'Enter']).at(-1)).toBe('scanned');
    expect(scanned.mock.calls.map(([code]) => code)).toEqual(['40000001', '40000002', '40000003']);
  });

  it('W04.4, W27.1: right after a scan, what a person types and a scan that stalls are none', () => {
    const { send, scanned, wait } = listen();
    send([...'40000001', 'Enter']);
    send([...'500', 'Enter'], 120); // typed by hand
    send([...'40000002', 'Enter']);
    wait(1000);
    send([...'40000003', 'Enter']);
    wait(100);
    send([...'4000']);
    wait(200);
    expect(send([...'0004567', 'Enter']).at(-1)).toBe('following');
    expect(scanned.mock.calls.map(([code]) => code)).toEqual(['40000001', '40000003']);
  });

  it('W04.4: typing by hand, few characters, a held key, shortcuts and a changed focus are none', () => {
    const { send, scanned, wait } = listen();
    const other = new EventTarget();
    const attempts: (() => void)[] = [
      () => send([...'40000001', 'Enter'], 100),
      () => send([...'12345', 'Enter']),
      () => send([...'00000000'], 30, { repeat: true }) && send(['Enter'], 30),
      () => send([...'vvvvvvvv', 'Enter'], 10, { ctrlKey: true }),
      () => send([...'1234', 'Backspace', ...'5678901', 'Enter']),
      () => send([...'400']) && send([...'0000001', 'Enter'], 10, {}, other),
    ];
    for (const attempt of attempts) {
      attempt();
      wait(1000);
    }
    expect(scanned).not.toHaveBeenCalled();
  });

  it('W04.4, Q-UX-1: Enter on another element than the last character does not follow it', () => {
    const { send } = listen();
    send(['b']);
    expect(send(['Tab', 'Enter'], 10, {}, new EventTarget())).toEqual([undefined, undefined]);
  });

  it('W04.4, Q-UX-1: a space pressed by hand belongs to no code: the space or Enter after it counts, however soon', () => {
    const { send } = listen();
    const button = document.createElement('button');
    expect(send([' ', ' ', 'ArrowUp', ' ', 'Enter'], 100, {}, button)).toEqual(Array(5).fill(undefined));
    expect(send([' ', 'o', ' '], 5, {}, button)).toEqual(Array(3).fill(undefined));
  });

  it('W04.4, Q-UX-1: a letter that finds an entry is no scan: the space or Enter after it counts, however soon', () => {
    const { send, wait } = listen();
    const list = document.createElement('div');
    expect(send(['o', 'Enter'], 5, {}, list)).toEqual([undefined, undefined]);
    wait(1000);
    expect(send(['o', 'r', 'g', ' '], 100, {}, list)).toEqual(Array(4).fill(undefined));
    wait(1000);
    send(['o', 'r'], 5, {}, list);
    expect(send(['Enter'], 400, {}, list)).toEqual(['following']); // two as fast as a scanner sends them
  });

  it('W04.4, Q-UX-1: Escape, an arrow or a shortcut ends what may be a code', () => {
    const { send } = listen();
    const cell = document.createElement('div');
    expect(send(['9', 'Escape', '7', 'Enter'], 5, {}, cell)).toEqual(Array(4).fill(undefined));
    expect(send(['9', '8', 'Escape', 'Enter'], 5, {}, cell).at(-1)).toBeUndefined();
  });

  it('W04.4, W05.1: Enter with Ctrl is a shortcut, never the end of a scan', () => {
    const { send, scanned } = listen();
    send([...'40000001'], 5);
    expect(send(['Enter'], 5, { ctrlKey: true })).toEqual([undefined]);
    expect(scanned).not.toHaveBeenCalled();
  });

  it('W04.4, W00.7: no key counts while blocked, nor the rest of a scan that began then', () => {
    const { send, scanned, block, wait } = listen();
    block(true);
    expect(send([...'4000'])).toEqual(Array(4).fill('blocked'));
    block(false);
    expect(send([...'0001', 'Enter'])).toEqual(Array(5).fill('blocked'));
    expect(scanned).not.toHaveBeenCalled();
    wait(1000);
    send([...'40000002', 'Enter']);
    expect(scanned).toHaveBeenCalledExactlyOnceWith('40000002', expect.any(Number));
  });
});
