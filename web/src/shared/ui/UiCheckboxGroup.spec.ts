import { render, screen } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { defineComponent, h, nextTick, ref } from 'vue';
import UiCheckboxGroup from './UiCheckboxGroup.vue';

const OPTIONS = [{ value: 'a', label: 'First', disabled: true }, { value: 'b', label: 'Second' }, { value: 'c', label: 'Third' }];

function renderGroup(options = ref(OPTIONS)) {
  const chosen = ref<string[]>(['c']);
  let left = 0;
  render(defineComponent({ setup: () => () => [h(UiCheckboxGroup<(typeof OPTIONS)[number]>, { id: 'group', label: 'Letters', options: options.value, modelValue: chosen.value,
    'onUpdate:modelValue': (value: string[]) => { chosen.value = value; }, onBlur: () => { left += 1; } }, { option: ({ option }: { option: { label: string } }) => option.label }),
  h('button', 'Next')] }));
  return { user: userEvent.setup(), chosen, options, left: () => left };
}

describe('several of a few records (W20.3, Q-UX-1)', () => {
  it('Q-UX-1: named group and boxes; the value has the order of the options, and the id leads to the first usable box', async () => {
    const { user, chosen, left } = renderGroup();
    expect(screen.getByRole('group', { name: 'Letters' })).toBeInTheDocument();
    expect(screen.getByRole('checkbox', { name: 'First' })).toBeDisabled();
    expect(document.getElementById('group')).toBe(screen.getByRole('checkbox', { name: 'Second' }));
    await user.tab();
    await user.keyboard(' ');
    expect(chosen.value).toEqual(['b', 'c']);
    await user.tab();
    expect(left()).toBe(0); // still inside
    await user.keyboard(' ');
    expect(chosen.value).toEqual(['b']);
    await user.tab();
    expect(left()).toBe(1);
  });

  it('Q-UX-1: a box that goes, or can no longer be used, hands the focus to the next one, the last to the one before it; elsewhere the focus stays', async () => {
    const { user, options } = renderGroup(ref(['a', 'b', 'c', 'd'].map((value) => ({ value, label: value, disabled: false }))));
    const box = (name: string) => screen.getByRole('checkbox', { name });
    await user.click(box('b'));
    options.value = options.value.filter(({ value }) => value !== 'b');
    await nextTick();
    expect(box('c')).toHaveFocus();
    options.value = options.value.map((one) => ({ ...one, disabled: one.value === 'c' }));
    await nextTick();
    expect(box('d')).toHaveFocus();
    options.value = options.value.filter(({ value }) => value !== 'd');
    await nextTick();
    expect(box('a')).toHaveFocus();
    await user.click(screen.getByRole('button', { name: 'Next' }));
    options.value = options.value.filter(({ value }) => value !== 'a');
    await nextTick();
    expect(screen.getByRole('button', { name: 'Next' })).toHaveFocus();
  });

  it('Q-UX-1: the whole group goes with the choice made in it: the focus goes to the element that keeps it for the group', async () => {
    const user = userEvent.setup();
    const chosen = ref(['b']);
    render(defineComponent({ setup: () => () => h('section', { 'aria-label': 'Home', tabindex: -1, 'data-focus-home': '' }, chosen.value.length === 0 ? [] : [
      h(UiCheckboxGroup<(typeof OPTIONS)[number]>, { id: 'group', label: 'Letters', options: OPTIONS, modelValue: chosen.value,
        'onUpdate:modelValue': (value: string[]) => { chosen.value = value; } }, { option: ({ option }: { option: { label: string } }) => option.label })]) }));
    await user.click(screen.getByRole('checkbox', { name: 'Second' }));
    expect(screen.queryByRole('group')).toBeNull();
    await vi.waitFor(() => expect(screen.getByRole('region', { name: 'Home' })).toHaveFocus());
  });
});
