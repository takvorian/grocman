import { screen } from '@testing-library/vue';
import { describe, expect, it } from 'vitest';
import { defineComponent, h } from 'vue';
import { usePageAccess } from '@/app/navigation/pageAccess';
import { FEATURES } from '@/app/features/registry';
import { defineFeature } from '@/app/features/feature';
import { onPage, pageBecomes, routeIs } from '@/test/events';
import { renderStock } from '@/test/stock/stockPages';
import StockList from './StockList.vue';

/** W03: what the list tells the page around it. */
const Page = defineComponent({
  setup() {
    const access = usePageAccess();
    return () => h(StockList, { access, preset: { location: '3' } }, {
      head: ({ filters, search }: { filters: unknown; search: string }) =>
        [h('h1', 'Around'), h('output', { 'aria-label': 'handed on' }, JSON.stringify({ filters, search }))],
    });
  },
});
const AROUND = defineFeature({ name: 'around', routes: [{ path: 'around', name: 'around', component: Page }] });
const handedOn = () => JSON.parse(screen.getByRole('status', { name: 'handed on' })
  .textContent) as { filters: object; search: string };

describe('the list of the stock (W03)', () => {
  it('W03.1: hands the page what it is narrowed by now, from the address as well as chosen', async () => {
    const { router, user } = await renderStock({ features: [...FEATURES, AROUND] });
    await router.push('/around');
    await routeIs(router, ({ name }) => expect(name).toBe('around'));
    await onPage(() => screen.queryByRole('option', { name: 'Pantry' }));
    expect(handedOn()).toMatchObject({ filters: { location: '3' }, search: '' });
    await user.selectOptions(screen.getByRole('combobox', { name: 'Location' }), 'Fridge');
    await user.type(screen.getByRole('searchbox'), 'Milk');
    await pageBecomes(() => expect(handedOn()).toMatchObject({ filters: { location: '1' }, search: 'Milk' }));
  });
});
