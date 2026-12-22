/** White space of a name: every Unicode space separator and the ASCII controls tab, LF, VT, FF and CR. */
const WHITE_SPACE = /[\p{Zs}\t\n\v\f\r]+/gu;
/** A letter with the marks after it, up to the next character that is no mark. */
const LETTER_WITH_MARKS = /\p{L}\p{M}+/gu;
/** Combining diacritical marks: accents, removed where they sit on a letter (≠ stays different from =). */
const ACCENTS = /[\u0300-\u036f]/g;
/** Everything but printable ASCII, and the braces of the escapes themselves. */
const TO_ESCAPE = /[^ -~]|[{}]/gu;
const HEXADECIMAL = 16;

/**
 * The key by which the server compares and searches names (backend `UniqueNames.comparisonKey`, same steps in the same
 * order): NFKD, lower case, `ß` as `ss`, final sigma as sigma, accents removed from letters, white space trimmed and
 * collapsed, everything outside printable ASCII written as `{hex}`. For lists that are searched in the browser because
 * their endpoint has no search; what is unique is decided by the server alone.
 */
export function comparisonKey(name: string): string {
  return name.normalize('NFKD').toLowerCase().replaceAll('ß', 'ss').replaceAll('ς', 'σ')
    .replace(LETTER_WITH_MARKS, (letter) => letter.replace(ACCENTS, ''))
    .replace(WHITE_SPACE, ' ').replace(/^ | $/g, '')
    .replace(TO_ESCAPE, (character) => `{${(character.codePointAt(0) ?? 0).toString(HEXADECIMAL)}}`);
}
