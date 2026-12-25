import { render, screen } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { defineComponent, ref } from 'vue';
import UiTabs from './UiTabs.vue';

const TABS = [{ value: 'data', label: 'Data' }, { value: 'codes', label: 'Codes', count: '3' },
  { value: 'prices', label: 'Prices' }];

function renderTabs(first = 'data') {
  const chosen = ref(first);
  render(defineComponent({
    components: { UiTabs },
    setup: () => ({ chosen, tabs: TABS }),
    template: '<UiTabs v-model="chosen" :tabs="tabs" label="Parts">Content of {{ chosen }}</UiTabs>',
  }));
  return { chosen, user: userEvent.setup() };
}
const tab = (name: string) => screen.getByRole('tab', { name });

describe('tabs inside a page (W04.1, Q-UX-1)', () => {
  it('W04.1: the chosen tab names its panel, a tab shows the number of its entries', async () => {
    const { user } = renderTabs();
    expect(screen.getByRole('tablist', { name: 'Parts' })).toBeInTheDocument();
    expect(tab('Data')).toHaveAttribute('aria-selected', 'true');
    expect(screen.getByRole('tabpanel', { name: 'Data' })).toHaveTextContent('Content of data');
    expect(tab('Data')).toHaveAttribute('aria-controls', screen.getByRole('tabpanel').id);
    await user.click(tab('Codes (3)'));
    expect(screen.getByRole('tabpanel', { name: 'Codes (3)' })).toHaveTextContent('Content of codes');
    expect(tab('Data')).toHaveAttribute('aria-selected', 'false');
    expect(tab('Data')).not.toHaveAttribute('aria-controls');
  });

  it('Q-UX-1: one tab stop; arrows, Home and End move the focus, Enter and the space bar choose', async () => {
    const { chosen, user } = renderTabs('codes');
    await user.tab();
    expect(tab('Codes (3)')).toHaveFocus();
    await user.keyboard('{ArrowRight}');
    expect(tab('Prices')).toHaveFocus();
    expect(chosen.value).toBe('codes');
    await user.keyboard('{ArrowRight}');
    expect(tab('Data')).toHaveFocus();
    await user.keyboard('{ArrowLeft}{Enter}');
    expect(chosen.value).toBe('prices');
    await user.keyboard('{Home} ');
    expect(chosen.value).toBe('data');
    await user.keyboard('{End}x');
    expect(tab('Prices')).toHaveFocus();
    expect(chosen.value).toBe('data');
  });

  it('W04.1: keys with Alt, Ctrl or Meta stay with the browser (Alt+Left is "back")', async () => {
    const { user } = renderTabs('codes');
    await user.tab();
    const taken: boolean[] = [];
    tab('Codes (3)').parentElement?.addEventListener('keydown', (event) => taken.push(event.defaultPrevented));
    await user.keyboard('{Alt>}{ArrowLeft}{/Alt}{Control>}{Home}{/Control}{Meta>}{ArrowRight}{/Meta}');
    expect(tab('Codes (3)')).toHaveFocus();
    expect(taken).not.toContain(true);
  });

  it('W04.1: without a chosen tab nothing is marked', () => {
    renderTabs('unknown');
    expect(screen.queryByRole('tab', { selected: true })).toBeNull();
    expect(screen.getByRole('tabpanel')).not.toHaveAttribute('aria-labelledby');
  });
});
