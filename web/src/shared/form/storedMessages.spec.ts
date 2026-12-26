import { describe, expect, it } from 'vitest';
import { computed } from 'vue';
import { appI18n, textKey } from '@/shared/i18n';
import { setUpApp, withSetup } from '@/test/app';
import { testUser } from '@/test/fakeServer';
import { TRY_AGAIN, useStoredMessages, type StoredFieldMessage, type StoredText } from './storedMessages';
import { calendarDate, decimal } from './validators';

/** The texts of both languages, and a function that draws with `useStoredMessages` like a template. */
async function drawing() {
  const { session, language } = setUpApp({ user: testUser() });
  await session.restore();
  await language.adoptUser(testUser({ language: 'de' }));
  appI18n.global.locale.value = 'en';
  return { stored: withSetup(() => useStoredMessages()), speak: (code: string) => {
    appI18n.global.locale.value = code;
  } };
}

describe('messages as a page keeps them (Q-I18N-3)', () => {
  it('M1-W0b (D) Q-I18N-3: numbers, dates and texts among the arguments follow the language when drawn', async () => {
    const { stored, speak } = await drawing();
    const messages: StoredText[] = [
      { key: textKey('web.form.max'), args: [{ number: 1234.5 }] },
      { key: textKey('web.form.invalidDate'), args: [{ date: '1900-01-01' }, { date: '9999-12-31' }] },
      { key: textKey('web.form.fieldMessage'), args: [{ key: textKey('web.form.save') }, 'Milk'] },
    ];
    const drawn = computed(() => messages.map((message) => stored.text(message)));
    expect(drawn.value).toEqual(['The largest allowed value is 1,234.5.',
      'Please enter a date between 01/01/1900 and 12/31/9999.', 'Save: Milk']);
    speak('de');
    expect(drawn.value).toEqual(['Der größte erlaubte Wert ist 1.234,5.',
      'Bitte geben Sie ein Datum zwischen 01.01.1900 und 31.12.9999 ein.', 'Speichern: Milk']);
  });

  it('M1-W0b (D) Q-I18N-3: the rules of a form hand out values, not formatted strings', async () => {
    const { stored, speak } = await drawing();
    const tooLarge = decimal({ fractionDigits: 1, max: 1234.5 })('2000', { values: {} }) as StoredFieldMessage;
    const noDate = calendarDate()('2026-02-30', { values: {} }) as StoredFieldMessage;
    speak('de');
    expect(stored.fieldMessages([tooLarge, noDate]).map((entry) => entry.message)).toEqual([
      'Der größte erlaubte Wert ist 1.234,5.', 'Bitte geben Sie ein Datum zwischen 01.01.1900 und 31.12.9999 ein.']);
  });

  it('M1-W0b (D) Q-I18N-3: outside of a form a foreign server text asks to try again, not to save', async () => {
    const { stored, speak } = await drawing();
    const reason: StoredFieldMessage = { code: 'X', text: 'In use.', language: 'en' };
    expect(stored.text(reason, TRY_AGAIN)).toBe('In use.');
    speak('de');
    const again = 'Die Begründung des Servers liegt in dieser Sprache nicht vor. Bitte versuchen Sie es erneut, um sie '
      + 'zu sehen.';
    expect(stored.text(reason, TRY_AGAIN)).toBe(again);
    expect(stored.fieldMessages([reason, reason], TRY_AGAIN)).toEqual([{ code: 'X', message: again }]);
  });
});
