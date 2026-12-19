import { render, screen } from '@testing-library/vue';
import { describe, expect, it } from 'vitest';
import { defineComponent, h, nextTick } from 'vue';
import { resetI18n } from '@/test/app';
import { appI18n } from '@/shared/i18n';
import { DEFAULT_TIME_ZONE, setInstallationTimeZone } from './timeZone';
import { useFormat } from './useFormat';

describe('useFormat (W00.3, Q-I18N-6)', () => {
  it('formats in the language of the user interface and follows a switch at once', async () => {
    resetI18n();
    const Probe = defineComponent({
      setup() {
        const format = useFormat();
        return () => h('p', { 'data-testid': 'formatted' }, [
          format.number(1250.5), ' ', format.amount(1250.5, 'g'), ' ', format.date('2026-12-18'), ' ',
          format.dateTime('2026-12-18T09:05:00Z'), ' ', format.relativeDuration(120), ' ',
          format.today(new Date('2026-12-18T23:30:00Z')),
        ].join(''));
      },
    });
    render(Probe, { global: { plugins: [appI18n] } });
    expect(screen.getByTestId('formatted').textContent)
      .toBe('1,250.5 1,250.5\u00a0g 12/18/2026 12/18/2026, 10:05 AM in 2 minutes 2026-12-19');

    appI18n.global.locale.value = 'de';
    await nextTick();

    expect(screen.getByTestId('formatted').textContent)
      .toBe('1.250,5 1.250,5\u00a0g 18.12.2026 18.12.2026, 10:05 in 2 Minuten 2026-12-19');
  });

  it('L4: instants and "today" follow the installation time zone (one seam)', async () => {
    resetI18n();
    const Probe = defineComponent({
      setup() {
        const format = useFormat();
        return () => h('p', { 'data-testid': 'zoned' },
          `${format.dateTime('2026-12-18T23:30:00Z')} ${format.today(new Date('2026-12-18T23:30:00Z'))}`);
      },
    });
    render(Probe, { global: { plugins: [appI18n] } });
    expect(screen.getByTestId('zoned').textContent).toBe('12/19/2026, 12:30 AM 2026-12-19');
    setInstallationTimeZone('America/Los_Angeles');
    await nextTick();
    expect(screen.getByTestId('zoned').textContent).toBe('12/18/2026, 03:30 PM 2026-12-18');
    setInstallationTimeZone(DEFAULT_TIME_ZONE);
  });
});
