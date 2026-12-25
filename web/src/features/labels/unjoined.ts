/** ZERO WIDTH NON-JOINER: keeps the letters beside it apart and is not seen itself. */
const NON_JOINER = '\u200c';
/** Between two Arabic letters; the marks of the first one stay with it. */
const BETWEEN_LETTERS = /(?<=(?=\p{Script_Extensions=Arabic})\p{L}\p{M}*)(?=(?=\p{Script_Extensions=Arabic})\p{L})/gu;

/**
 * W27.3, D42: a line as the PDF draws it, which prints each Arabic letter in its isolated form; a browser would join
 * them. Only for the drawing: names, texts in words and requests keep the text as it is.
 */
export function unjoined(line: string): string {
  return line.replaceAll(BETWEEN_LETTERS, NON_JOINER);
}
