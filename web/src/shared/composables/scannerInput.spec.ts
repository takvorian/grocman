import { describe, expect, it, vi } from 'vitest';
import { contentOf, keepsContent, putBack, scannerInput, wouldPress, type InputContent, type ScannerKey } from './scannerInput';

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
  }, send(keys: readonly (string | KeyboardEvent)[], gap = 10, init: KeyboardEventInit = {}, target: EventTarget | null = null) {
    return keys.map((key) => {
      now += gap;
      const event = typeof key === 'string' ? new KeyboardEvent('keydown', { key, ...init }) : key;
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

describe('an element whose parts take what is typed in turn (W06.3, W04.4)', () => {
  function table() {
    const element = document.createElement('table');
    element.innerHTML = '<tr><td tabindex="0"></td><td><input></td></tr>';
    const [cell, editor] = [element.querySelector('td') as HTMLElement, element.querySelector('input') as HTMLInputElement];
    return { element, cell, editor };
  }

  it('W06.3: is one target of a scan, once it is marked and has said what it keeps', () => {
    const { element, cell, editor } = table();
    const { scanned, send, wait } = listen();
    send(['4'], 10, {}, cell);
    send([...'012345', 'Enter'], 10, {}, editor);
    expect(scanned).not.toHaveBeenCalled(); // two elements
    element.setAttribute('data-keeps-content', '');
    wait(1000);
    send(['4'], 10, {}, cell);
    expect(send([...'012345', 'Enter'], 10, {}, editor).at(-1)).toBe('scanned');
    expect(scanned).toHaveBeenCalledWith('4012345', expect.anything());
  });

  it('W06.3, Q-UX-1: for what is held back from a person every part of it is an element of its own', () => {
    const { element, cell, editor } = table();
    element.setAttribute('data-keeps-content', '');
    const { send, wait } = listen();
    send(['o'], 10, {}, cell);
    expect(send(['r'], 40, {}, editor)).toEqual([undefined]);
    expect(send([' ', 'Enter'], 200, {}, editor)).toEqual([undefined, undefined]);
    wait(1000);
    expect(send(['a', 'b'], 40, {}, editor)).toEqual([undefined, 'following']); // two keys in the same one
    expect(send([' '], 200, {}, editor)).toEqual(['following']);
  });

  it('W06.3: gives its content back itself; without having said so a field in it is an ordinary one', () => {
    const { element, cell, editor } = table();
    element.setAttribute('data-keeps-content', '');
    expect(contentOf(cell)).toBeUndefined();
    expect(contentOf(editor)).toEqual({ element: editor, text: '' });
    const restore = vi.fn();
    keepsContent(element, () => restore);
    for (const part of [cell, editor]) {
      putBack(contentOf(part) as InputContent);
    }
    expect(restore).toHaveBeenCalledTimes(2);
    expect(contentOf(document.createElement('input'))).toMatchObject({ text: '' });
  });
});

describe('a hand scanner (W04.4, FM-P-4)', () => {
  it('W04.4: fast characters and Enter are a scan, with the state before the first of them', () => {
    const { send, scanned, wait } = listen();
    expect(send([...'40000001', 'Enter'])).toEqual([undefined, ...Array<string>(7).fill('following'), 'scanned']);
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
    expect(send([' ', ' ', 'ArrowUp', ' ', 'Enter'], 100, {}, document.createElement('button'))).toEqual(Array(5).fill(undefined));
  });

  it('W04.4, Q-UX-1: a letter that finds an entry is no scan: the space or Enter after it counts, however soon', () => {
    const { send, wait } = listen();
    const list = document.createElement('div');
    expect(send(['o', 'Enter'], 100, {}, list)).toEqual([undefined, undefined]);
    wait(1000);
    expect(send(['o', 'r', 'g', ' '], 100, {}, list)).toEqual(Array(4).fill(undefined));
  });

  it('W04.4, Q-UX-1: Escape, an arrow or a shortcut of a person ends what may be a code', () => {
    const { send, wait } = listen();
    const cell = document.createElement('div');
    expect(send(['9', 'Escape', '7', 'Enter'], 100, {}, cell)).toEqual(Array(4).fill(undefined));
    for (const [key, init] of [['Escape', {}], ['ArrowDown', {}], ['Enter', { ctrlKey: true }], ['c', { ctrlKey: true }]] as const) {
      wait(1000);
      send(['9', '8'], 5, {}, cell);
      expect(send([key], 100, init, cell)).toEqual([undefined]);
      expect(send(['Enter'], 100, {}, cell)).toEqual([undefined]);
    }
  });

  it('W04.4, W05.1: Enter with Ctrl is a shortcut, never the end of a scan', () => {
    const { send, scanned, wait } = listen();
    send([...'40000001'], 5);
    expect(send(['Enter'], 100, { ctrlKey: true })).toEqual([undefined]);
    wait(1000);
    send([...'40000001'], 5);
    expect(send(['Enter'], 5, { ctrlKey: true })).toEqual(['following']); // no person is that fast
    expect(scanned).not.toHaveBeenCalled();
  });

  /** Keys, the time before each of them, and whether Ctrl is held. */
  type Part = [keys: string, gap: number, init?: KeyboardEventInit];
  const CODE = '4001234567893';
  const CTRL = { ctrlKey: true };
  it.each<[string, Part[], string[], string[]]>([
    // what presses nothing
    ['a whole scan', [[CODE, 5], ['\n', 5]], [], [CODE]],
    ['a space as the second character', [['A', 5], [' ', 1], ['1234567', 1], ['\n', 1]], [], ['A 1234567']],
    ['a space as the third character', [['AB 123456', 5], ['\n', 5]], [], ['AB 123456']],
    ['one character and Enter', [['7', 5], ['\n', 5]], [], []],
    ['two characters and Enter', [['78', 5], ['\n', 5]], [], []],
    ['a stall of 600 ms before the last character', [[CODE.slice(0, -1), 5], [CODE.slice(-1), 600], ['\n', 5]], [], []],
    ['gaps of 5 and 70 ms', [['400123', 5], ['4', 70], ['567893', 5], ['\n', 70]], [], []],
    ['a scan 200 ms after another key', [['x', 5], ['4', 200], [CODE.slice(1), 5], ['\n', 5]], [], []],
    ['a second Enter', [[CODE, 5], ['\n', 5], ['\n', 5]], [], [CODE]],
    ['the separator Ctrl+] before Enter', [[CODE, 5], [']', 5, CTRL], ['\n', 5]], [], []],
    ['the separator Ctrl+^ before Enter that comes late', [[CODE, 5], ['^', 5, CTRL], ['\n', 300]], [], []],
    ['the separator Ctrl+] between two parts with a space', [['A1', 5], [']', 5, CTRL], [' 234567', 5], ['\n', 5]], [], []],
    // accepted: nobody can know yet that more will follow
    ['a space as the first character', [[' 12345678', 5], ['\n', 5]], [' '], [' 12345678']],
    // accepted limit (a): such a scanner was never recognised; its Enter is that of a person
    ['gaps of 60 ms', [[CODE, 60], ['\n', 60]], ['Enter'], []],
    ['a stall of 600 ms before Enter', [[CODE, 5], ['\n', 600]], ['Enter'], []],
    // accepted limit (b): two keys of a person within 50 ms take the next one along
    ['two keys of a person within 40 ms, then Enter', [['o', 5], ['r', 40], ['\n', 400]], [], []],
    ['two keys of a person within 40 ms, then a space', [['o', 5], ['r', 40], [' ', 400]], [], []],
    // ... but only that one: at the speed of a person it ends the run
    ['two keys of a person within 40 ms, then Enter three times', [['o', 5], ['r', 40], ['\n\n\n', 100]], ['Enter', 'Enter'], []],
    ['two keys of a person within 40 ms, then a space four times', [['o', 5], ['r', 40], ['    ', 300]], [' ', ' ', ' '], []],
    ['two keys of a person within 40 ms, then a space and Enter', [['o', 5], ['r', 40], [' ', 300], ['\n', 300]], ['Enter'], []],
    ['a space, an arrow within 40 ms, then a space twice (an order by keyboard)', [[' ', 5], ['\t', 40], ['  ', 200]], [' ', ' '], []],
    // what a scanner sends within 50 ms after the key held back still belongs to it
    ['a stall of 300 ms before two Enters', [[CODE, 5], ['\n', 300], ['\n', 5]], [], []],
    ['a stall of 70 ms before the last character and before Enter', [['400123', 5], ['4', 70], ['\n', 70]], [], []],
    ['a stall of 70 ms before a space', [['A1', 5], [' ', 70], ['234567', 5], ['\n', 5]], [], []],
    ['two spaces as the first characters', [['  1234567', 5], ['\n', 5]], [' '], ['  1234567']],
    // a person
    ['a letter, then Enter', [['o', 5], ['\n', 100]], ['Enter'], []],
    ['a letter, then a space', [['o', 5], [' ', 100]], [' '], []],
    ['a space twice', [[' ', 5], [' ', 100]], [' ', ' '], []],
  ])('W04.4, W00.8, Q-UX-1: what presses the button with the focus: %s', (_what, parts, pressed, codes) => {
    const { send, scanned, wait } = listen();
    const button = document.createElement('button');
    wait(1000);
    const pressing: string[] = [];
    for (const [keys, gap, init = {}] of parts) {
      for (const key of [...keys].map((character) => (character === '\n' ? 'Enter' : character === '\t' ? 'ArrowUp' : character))) {
        const [kind] = send([key], gap, init, button);
        const event = new KeyboardEvent('keydown', { key });
        Object.defineProperty(event, 'target', { value: button });
        if (['Enter', ' '].includes(key) && !wouldPress(kind, event)) {
          pressing.push(key);
        }
      }
    }
    expect(pressing).toEqual(pressed);
    expect(scanned.mock.calls.map(([code]) => code)).toEqual(codes);
  });

  it('W04.4, W01.1: an event without a key, which browsers send when they fill in a field, is none of a scan and ends none', () => {
    const { send, scanned } = listen();
    const keyless = (): void => {
      const event = new Event('keydown') as KeyboardEvent;
      expect(wouldPress(send([event])[0], event)).toBe(false);
    };
    keyless();
    send([...'40000'], 5);
    keyless();
    expect(send([...'001', 'Enter'], 5).at(-1)).toBe('scanned');
    expect(scanned).toHaveBeenCalledExactlyOnceWith('40000001', expect.any(Number));
  });

  it('W04.4, Q-UX-1: a key held down is of no scanner: what follows counts', () => {
    const { send } = listen();
    const cell = document.createElement('div');
    send(['9', '8'], 5, {}, cell);
    expect(send(['ArrowDown', 'ArrowDown'], 30, { repeat: true }, cell)).toEqual([undefined, undefined]);
    expect(send(['Enter'], 100, {}, cell)).toEqual([undefined]);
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
