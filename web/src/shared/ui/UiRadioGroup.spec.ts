import { render, screen } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { defineComponent, h, nextTick, ref } from 'vue';
import UiRadioGroup from './UiRadioGroup.vue';

interface Letter {
  value: string;
  disabled?: boolean;
  note?: string;
}
const LETTERS: Letter[] = [{ value: 'a', disabled: true, note: 'Used up' }, { value: 'b' }, { value: 'c', disabled: true, note: 'Lost' }, { value: 'd', note: 'The last one' }];
const radio = (name: string) => screen.getByRole('radio', { name });

function renderGroup(first = '') {
  const chosen = ref(first);
  const options = ref(LETTERS);
  render(defineComponent({ setup: () => () => [h('button', 'Before'), h(UiRadioGroup<Letter>, { id: 'group', label: 'Letters', options: options.value,
    modelValue: chosen.value, 'onUpdate:modelValue': (value: string) => { chosen.value = value; } }, { option: ({ option }: { option: Letter }) => `Letter ${option.value}` }),
  h('button', 'After')] }));
  const change = async (value: string, more: Partial<Letter>): Promise<void> => {
    options.value = options.value.map((one) => (one.value === value ? { ...one, ...more } : one));
    await nextTick();
  };
  return { user: userEvent.setup(), chosen, change };
}

describe('one of a few records, some of which cannot be chosen (W20.4, Q-UX-1)', () => {
  it('Q-UX-1: an option that is disabled cannot be chosen and says why in its description; a note of another one is said, too', async () => {
    const { user, chosen } = renderGroup('b');
    expect(radio('Letter a')).toBeDisabled();
    expect(radio('Letter a')).toHaveAccessibleDescription('Used up');
    expect(radio('Letter b')).not.toHaveAccessibleDescription();
    expect(radio('Letter d')).toBeEnabled();
    expect(radio('Letter d')).toHaveAccessibleDescription('The last one');
    await user.click(screen.getByText('Letter a'));
    await user.click(screen.getByText('Used up'));
    expect(chosen.value).toBe('b');
  });

  it('Q-UX-1: Tab leads to the first option that can be chosen, the arrow keys pass over one that cannot', async () => {
    const { user, chosen } = renderGroup();
    await user.tab();
    await user.tab();
    expect(radio('Letter b')).toHaveFocus();
    expect(document.getElementById('group')).toBe(radio('Letter b'));
    await user.keyboard('{ArrowDown}');
    expect(radio('Letter d')).toHaveFocus();
    expect(chosen.value).toBe('d');
    await user.keyboard('{ArrowDown}');
    expect(chosen.value).toBe('b');
  });

  it('Q-UX-1: the chosen option becomes disabled: it stays chosen, the focus goes to the next one that can be used, and the id with it', async () => {
    const { user, chosen, change } = renderGroup();
    await user.click(radio('Letter b'));
    await change('b', { disabled: true, note: 'Gone' });
    expect(chosen.value).toBe('b');
    expect(radio('Letter b')).toBeChecked();
    expect(radio('Letter b')).toHaveAccessibleDescription('Gone');
    expect(radio('Letter d')).toHaveFocus();
    expect(radio('Letter d')).not.toBeChecked(); // nobody has chosen it
    expect(document.getElementById('group')).toBe(radio('Letter d'));
    await user.keyboard(' ');
    expect(chosen.value).toBe('d');
  });

  it('Q-UX-1: a focus outside the group stays where it is', async () => {
    const { user, change } = renderGroup('b');
    await user.click(screen.getByRole('button', { name: 'After' }));
    await change('b', { disabled: true });
    expect(screen.getByRole('button', { name: 'After' })).toHaveFocus();
  });
});
