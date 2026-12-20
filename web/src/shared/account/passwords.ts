import type { Validator } from '@/shared/form';
import { textKey } from '@/shared/i18n';

/**
 * W01.3, W23.5, W24.1: a password is typed twice, so that a typing error does not lock anyone out; the repetition must
 * equal the field named. The text is the one of the forced change.
 */
export function sameAs(field: string): Validator {
  return (value, { values }) => (value !== (values as Record<string, unknown>)[field]
    ? { code: 'REPEAT_MISMATCH', key: textKey('web.password.mismatch') } : undefined);
}
