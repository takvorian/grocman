import { render, screen } from '@testing-library/vue';
import { describe, expect, it } from 'vitest';
import { defineComponent, h, nextTick } from 'vue';
import { resetI18n } from '@/test/app';
import { appI18n } from '@/shared/i18n';
import { useFormat } from './useFormat';

describe('useFormat (W00.3, Q-I18N-6)', () => {
  it('formats in the language of the user interface and follows a switch at once', async () => {
    resetI18n();
    const Probe = defineComponent({
      setup() {
        const format = useFormat();
        return () => h('p', { 'data-testid': 'formatted' }, [
          format.number(1250.5), ' ', format.amount(1250.5, 'g'), ' ', format.date('2026-12-18'), ' ',
          format.dateTime('2026-12-18T09:05:00Z', 'UTC'), ' ', format.relativeDuration(120),
        ].join(''));
      },
    });
    render(Probe, { global: { plugins: [appI18n] } });
    expect(screen.getByTestId('formatted').textContent)
      .toBe('1,250.5 1,250.5\u00a0g 12/18/2026 12/18/2026, 09:05 AM in 2 minutes');

    appI18n.global.locale.value = 'de';
    await nextTick();

    expect(screen.getByTestId('formatted').textContent)
      .toBe('1.250,5 1.250,5\u00a0g 18.12.2026 18.12.2026, 09:05 in 2 Minuten');
  });
});
