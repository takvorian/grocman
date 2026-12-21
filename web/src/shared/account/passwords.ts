import { computed, type ComputedRef } from 'vue';
import type { Validator } from '@/shared/form';
import { useFormat } from '@/shared/format';
import { textKey, useText } from '@/shared/i18n';
import { PASSWORD_MAX_BYTES, PASSWORD_MIN_LENGTH } from './limits';

/**
 * W01.3, W23.5, W24.1: a password is typed twice, so that a typing error does not lock anyone out; the repetition must
 * equal the field named. The text is the one of the forced change.
 */
export function sameAs(field: string): Validator {
  return (value, { values }) => (value !== (values as Record<string, unknown>)[field]
    ? { code: 'REPEAT_MISMATCH', key: textKey('web.password.mismatch') } : undefined);
}

/**
 * D13: the rules the server enforces for a new password, as the hint of the new-password field, so that they are
 * known before typing (the server stays the judge, its field errors stand below). `own`: the user's own change, which
 * must also differ from the current password; `ofUser`: an administrator sets another user's password.
 */
export function usePasswordRules(kind: 'own' | 'ofUser'): ComputedRef<string> {
  const { t } = useText();
  const format = useFormat();
  return computed(() => {
    const args = [format.number(PASSWORD_MIN_LENGTH), format.number(PASSWORD_MAX_BYTES)];
    return kind === 'own' ? t('web.password.rules', args) : t('web.password.rulesOfUser', args);
  });
}
