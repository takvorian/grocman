import { render, screen } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { defineComponent, h, ref } from 'vue';
import UiCheckboxGroup from './UiCheckboxGroup.vue';

const OPTIONS = [{ value: 'a', label: 'First', disabled: true }, { value: 'b', label: 'Second' }, { value: 'c', label: 'Third' }];

function renderGroup() {
  const chosen = ref<string[]>(['c']);
  let left = 0;
  render(defineComponent({ setup: () => () => [h(UiCheckboxGroup<(typeof OPTIONS)[number]>, { id: 'group', label: 'Letters', options: OPTIONS, modelValue: chosen.value,
    'onUpdate:modelValue': (value: string[]) => { chosen.value = value; }, onBlur: () => { left += 1; } }, { option: ({ option }: { option: { label: string } }) => option.label }),
  h('button', 'Next')] }));
  return { user: userEvent.setup(), chosen, left: () => left };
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
});
