import { render } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { computed, readonly, shallowRef } from 'vue';
import { appI18n } from '@/shared/i18n';
import { installUiKit } from '@/shared/ui/install';
import { setUpApp } from '@/test/app';
import { shippedTexts } from '@/test/shippedTexts';
import { expectReady } from '@/test/pageActions';
import { button } from '@/test/products/productPages';
import { MILK } from '@/test/products/creationPage';
import type { BarcodeLookup } from './barcodeLookup';
import type { LookupAnswer } from './lookupApi';
import LookupResult from './LookupResult.vue';

describe('the result of a barcode search beside a save (W05.1, W05.6)', () => {
  it('W05.6, FM-P-5, Q-UX-1: "Use …" takes no press but keeps the focus while something is saved or added', async () => {
    const { pinia, router } = setUpApp();
    appI18n.global.setLocaleMessage('en', Object.fromEntries(shippedTexts('en')));
    const answer: LookupAnswer = { code: MILK, status: 'KNOWN', product: { id: 1, name: 'Milk' }, attempts: [],
      similarProducts: [] };
    const nothing = readonly(shallowRef(undefined));
    const lookup: BarcodeLookup = { answer: computed(() => answer), running: nothing, failure: nothing,
      search: () => Promise.resolve(undefined), cancel: () => undefined, clear: () => undefined, restore: () => undefined };
    const user = userEvent.setup();
    const view = render(LookupResult, { props: { lookup, filled: '', called: true, busy: false, attaching: undefined },
      global: { plugins: [pinia, router, appI18n, { install: installUiKit }] } });
    const use = button('Use “Milk”');
    expectReady(use);
    use.focus();
    await view.rerender({ busy: true });
    await user.click(use);
    await user.keyboard('{Enter}');
    expect(view.emitted('use')).toBeUndefined();
    expect(use).toHaveFocus();
    expect(use).toHaveAttribute('aria-disabled', 'true');
    await view.rerender({ busy: false });
    await user.click(use);
    expect(view.emitted('use')).toEqual([[{ id: 1, name: 'Milk' }]]);
  });
});
