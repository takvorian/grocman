import type { MessageCompiler, MessageContext } from 'vue-i18n';

/** The only syntax of a text (Q-I18N-5, D20): `{n}` with a decimal index without leading zeros, as on the server. */
const PLACEHOLDER = /\{(0|[1-9]\d{0,8})\}/g;

/** The argument of a placeholder index, `undefined` when there is none. */
export type ArgumentLookup = (index: number) => unknown;

/**
 * Replaces `{n}` by argument n, literally; a placeholder without argument stays as it is (backend TextPattern.fill).
 * Every other character, `@ | $ < ' { }` included, is ordinary text.
 */
export function fillPlaceholders(text: string, argument: ArgumentLookup): string {
  return text.replace(PLACEHOLDER, (placeholder, index: string) => asText(argument(Number(index))) ?? placeholder);
}

/** Arguments are already formatted text (or plain numbers); anything else leaves the placeholder visible. */
function asText(value: unknown): string | undefined {
  if (typeof value === 'string') {
    return value;
  }
  return typeof value === 'number' || typeof value === 'bigint' ? String(value) : undefined;
}

/**
 * D20: the message compiler of vue-i18n. vue-i18n would interpret linked messages (`@:`), plurals (`|`), named
 * interpolation and literal syntax; texts from the server are plain text, so this compiler turns every text into a
 * function that only fills placeholders from the list arguments: `t('key', [first, second])`.
 */
export const plainTextCompiler: MessageCompiler = (message) => {
  const text = typeof message === 'string' ? message : '';
  return (context: MessageContext) => fillPlaceholders(text, (index) => context.list(index));
};
