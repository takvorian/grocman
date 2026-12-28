import { describe, expect, it } from 'vitest';
import { isUndoShortcut } from './undoShortcut';

function pressed(init: KeyboardEventInit, on: Element = document.body): boolean {
  let answer = false;
  const listen = (event: Event): void => {
    answer = isUndoShortcut(event as KeyboardEvent);
  };
  document.body.append(...(on === document.body ? [] : [on]));
  on.addEventListener('keydown', listen);
  on.dispatchEvent(new KeyboardEvent('keydown', init));
  on.removeEventListener('keydown', listen);
  return answer;
}
const inputOf = (type: string): HTMLInputElement => Object.assign(document.createElement('input'), { type });

describe('the shortcut that leads to "undo" (W00.8, Q-UX-1)', () => {
  it.each([
    ['American, Z', { key: 'z', code: 'KeyZ' }, true], ['American, Y', { key: 'y', code: 'KeyY' }, false],
    ['German, Z', { key: 'z', code: 'KeyY' }, true], ['German, Y', { key: 'y', code: 'KeyZ' }, false],
    ['caps lock', { key: 'Z', code: 'KeyY' }, true],
    ['macOS, American', { key: '\u03a9', code: 'KeyZ' }, true], ['macOS, German', { key: '\u03a9', code: 'KeyY' }, true],
    ['Cyrillic', { key: '\u044f', code: 'KeyZ' }, true], ['another key', { key: '\u0447', code: 'KeyX' }, false],
  ])('W00.8: %s', (_name, event, expected) => {
    expect(pressed({ ...event, altKey: true })).toBe(expected);
    expect(pressed(event)).toBe(false);
  });

  it('W00.8: is none with Ctrl (AltGr on Windows), the command key or AltGraph', () => {
    for (const more of [{ ctrlKey: true }, { metaKey: true }, { modifierAltGraph: true }]) {
      expect(pressed({ key: 'z', code: 'KeyZ', altKey: true, ...more })).toBe(false);
    }
  });

  it('W00.8: a character that Alt types into a text field stays a character; a letter Alt does not change types nothing', () => {
    const mac = { key: '\u03a9', code: 'KeyZ', altKey: true };
    expect(pressed(mac, inputOf('search'))).toBe(false);
    expect(pressed(mac, document.createElement('textarea'))).toBe(false);
    expect(pressed(mac, inputOf('radio'))).toBe(true);
    expect(pressed({ key: 'z', code: 'KeyY', altKey: true }, inputOf('search'))).toBe(true);
  });
});
