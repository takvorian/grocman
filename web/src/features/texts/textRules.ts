import type { TextResponse } from '@/api';
import { maxLength, required, type Validator } from '@/shared/form';
import { textKey } from '@/shared/i18n';

/**
 * Q-I18N-5, D20: the rules of a text the server checks on saving (backend `TextRules`, `TextPattern`), checked here
 * before sending where they are known: not blank, at most {@link TEXT_MAX_LENGTH} characters, braces only in
 * placeholders `{n}`, and exactly the placeholders of the English text. Storability (NUL, unpaired surrogates) is left
 * to the server, whose field error is shown at the cell.
 */

/** Column `ui_text.content` (backend `UiText.CONTENT_MAX_LENGTH`, contract `maxLength` of `text`). */
export const TEXT_MAX_LENGTH = 4000;
/** The only syntax of a text: `{n}`, a decimal index without leading zeros (backend `TextPattern`). */
const PLACEHOLDER = /\{(0|[1-9]\d{0,8})\}/g;
const BRACE = /[{}]/;

/** The placeholder indexes of a text, ascending. */
export function placeholdersOf(text: string): number[] {
  const indexes = new Set([...text.matchAll(PLACEHOLDER)].map((match) => Number(match[1])));
  return [...indexes].sort((left, right) => left - right);
}

/** The placeholders as they are written, for messages and hints: `{0}, {1}`. */
export function describePlaceholders(indexes: readonly number[]): string {
  return indexes.map((index) => `{${index}}`).join(', ');
}

/** Whether every brace belongs to a placeholder. */
export function isValidPattern(text: string): boolean {
  return !BRACE.test(text.replace(PLACEHOLDER, ''));
}

/**
 * The placeholders every translation of a key must have: those of the English shipped default, or of the English text
 * where nothing is shipped (as the server decides); `undefined` when the English entry is not known.
 */
export function referencePlaceholders(english: TextResponse | undefined): number[] | undefined {
  const reference = english?.defaultText ?? english?.text;
  return reference === undefined ? undefined : placeholdersOf(reference);
}

function samePlaceholders(text: string, reference: readonly number[]): boolean {
  const own = placeholdersOf(text);
  return own.length === reference.length && own.every((index, position) => index === reference[position]);
}

/** Braces only as placeholders (TEXT_PATTERN_INVALID on the server). */
function validPattern(): Validator {
  return (value) => (typeof value === 'string' && !isValidPattern(value)
    ? { code: 'TEXT_PATTERN_INVALID', key: textKey('web.texts.rule.pattern') } : undefined);
}

/** The placeholders of the English text, no more and no fewer (PLACEHOLDER_MISMATCH, PLACEHOLDERS_NOT_ALLOWED). */
function matchingPlaceholders(reference: readonly number[]): Validator {
  return (value) => {
    if (typeof value !== 'string' || samePlaceholders(value, reference)) {
      return undefined;
    }
    return reference.length === 0
      ? { code: 'PLACEHOLDERS_NOT_ALLOWED', key: textKey('web.texts.rule.noPlaceholders') }
      : { code: 'PLACEHOLDER_MISMATCH', key: textKey('web.texts.rule.placeholders'),
        args: [describePlaceholders(reference)] };
  };
}

/** The rules of one text; without known reference the placeholder rule is the server's alone. */
export function textValidators(reference: readonly number[] | undefined): Validator[] {
  const rules = [required(), maxLength(TEXT_MAX_LENGTH), validPattern()];
  return reference === undefined ? rules : [...rules, matchingPlaceholders(reference)];
}
