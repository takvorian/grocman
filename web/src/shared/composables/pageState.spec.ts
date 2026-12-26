import { describe, expect, it } from 'vitest';
import { effectScope } from 'vue';
import { textKey } from '@/shared/i18n';
import { pageStateTitle, recordTitle, showPageState, useRecordTitle } from './pageState';

describe('state of the page shown (W00.7, H5)', () => {
  it('W00.7: the latest state wins; removing an earlier one leaves it alone', () => {
    const gone = showPageState(textKey('web.record.gone.title'));
    const failed = showPageState(textKey('web.record.failed.title'));
    gone();
    expect(pageStateTitle().value).toBe('web.record.failed.title');
    failed();
    expect(pageStateTitle().value).toBeUndefined();
  });

  it('W00.1, W00.2, W00.7: a record that is gone is not named; the state comes before its name', () => {
    const page = effectScope();
    page.run(() => useRecordTitle(() => 'Milk'));
    expect(recordTitle().value).toBe('Milk');
    const gone = showPageState(textKey('web.record.gone.title'));
    expect(recordTitle().value).toBeUndefined();
    gone();
    expect(recordTitle().value).toBe('Milk');
    page.stop();
    expect(recordTitle().value).toBeUndefined();
  });
});
