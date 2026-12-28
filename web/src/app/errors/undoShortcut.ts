/** W00.8: the shortcut as the confirmation names it, by the letter on the key. */
export const UNDO_SHORTCUT = 'Alt+Z';
const LETTER = 'z';
/** What macOS makes of Option and the key of that letter. */
const OPTION_LETTER = '\u03a9';
/** Where that key is on the keyboards of most languages; on a German one Y is there. */
const USUAL_PLACE = 'KeyZ';
const LATIN = /^[a-z0-9]$/i;
const TYPED_INTO = 'input:not([type="checkbox"], [type="radio"]), textarea, [contenteditable]';

/**
 * W00.8, Q-UX-1: whether a key press is Alt and the key with the letter Z. The letter decides (`key`), not the place of the key
 * (`code`), which differs: Z and Y change places between a German and an American keyboard. Only where Alt or the layout
 * makes another character of the key than a Latin letter (macOS, Cyrillic), the place stands in for it. Such a character is one
 * the user can want in a text, so in a field that takes text it is typed and no shortcut.
 */
export function isUndoShortcut(event: KeyboardEvent): boolean {
  const { key, code, target } = event;
  if (!event.altKey || event.ctrlKey || event.metaKey || event.getModifierState('AltGraph')) {
    return false;
  }
  if (LATIN.test(key)) {
    return key.toLowerCase() === LETTER;
  }
  const isTyped = key.length === 1 && target instanceof Element && target.matches(TYPED_INTO);
  return !isTyped && (key === OPTION_LETTER || code === USUAL_PLACE);
}
