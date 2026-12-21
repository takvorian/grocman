import { describe, expect, it } from 'vitest';
import { textKey } from '@/shared/i18n';
import { pageStateTitle, showPageState } from './pageState';

describe('state of the page shown (W00.7, H5)', () => {
  it('W00.7: the latest state wins; removing an earlier one leaves it alone', () => {
    const gone = showPageState(textKey('web.record.gone.title'));
    const failed = showPageState(textKey('web.record.failed.title'));
    gone();
    expect(pageStateTitle().value).toBe('web.record.failed.title');
    failed();
    expect(pageStateTitle().value).toBeUndefined();
  });
});
