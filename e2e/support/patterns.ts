import type { Translate } from './texts';

const SPECIAL = /[.*+?^${}()|[\]\\]/g;
/** Stands where the number is until the rest of the text is escaped. */
const NUMBER = '#';

/** The text as a pattern that matches exactly it. */
function escaped(text: string): string {
  return text.replace(SPECIAL, '\\$&');
}

export function beginningWith(text: string): RegExp {
  return new RegExp(`^${escaped(text)}`);
}

/** These texts one after the other and nothing else, whatever white space is in and between them. */
export function onlyInOrder(texts: readonly string[]): RegExp {
  const inOrder = texts.map((text) => escaped(text).replaceAll(' ', '\\s+')).join('\\s*');
  return new RegExp(`^\\s*${inOrder}\\s*$`);
}

/** The text of a key whose only placeholder is a whole number that the test cannot know; the number is captured. */
export function withAnyNumber(t: Translate, key: string): RegExp {
  const text = escaped(t(key, [NUMBER])).replace(NUMBER, '([\\d.,]+)');
  return new RegExp(`^${text}$`);
}
