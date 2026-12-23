import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { render, screen } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { defineComponent, h, ref } from 'vue';
import UiIconChoice, { type IconOption } from './UiIconChoice.vue';

const OPTIONS: IconOption[] = [
  { value: 'COOK', label: 'Cook', icon: 'actionCook' }, { value: 'CUT', label: 'Cut', icon: 'actionCut' },
  { value: 'DRY', label: 'Dry', icon: 'actionDry' },
];

function renderChoice(initial: string, extra: Record<string, unknown> = {}) {
  const value = ref(initial);
  let blurs = 0;
  render(defineComponent({
    setup: () => () => h('div', [
      h(UiIconChoice, {
        id: 'symbol', label: 'Symbol', options: OPTIONS, modelValue: value.value,
        'onUpdate:modelValue': (next: string) => {
          value.value = next;
        },
        onBlur: () => {
          blurs += 1;
        },
        ...extra,
      }),
      h('button', 'Elsewhere'),
    ]),
  }));
  return { value, blurs: () => blurs, user: userEvent.setup() };
}

const radio = (name: string) => screen.getByRole('radio', { name });

describe('choice of a symbol (W09.1, shared)', () => {
  it('W09.1: every symbol is shown and has its name; the name of the chosen one is written', () => {
    renderChoice('CUT');
    expect(screen.getByRole('radiogroup', { name: 'Symbol' })).toBeInTheDocument();
    expect(screen.getAllByRole('radio').map((entry) => entry.getAttribute('aria-label'))).toEqual(['Cook', 'Cut', 'Dry']);
    expect([...document.querySelectorAll('[data-icon]')].map((icon) => icon.getAttribute('data-icon')))
      .toEqual(['actionCook', 'actionCut', 'actionDry']);
    expect(radio('Cut')).toBeChecked();
    expect(screen.getByText('Cut')).toBeInTheDocument();
  });

  it('W09.1, Q-UX-1: Tab reaches the chosen symbol, the arrow keys choose; the field id follows', async () => {
    const { user, value, blurs } = renderChoice('CUT');
    await user.tab();
    expect(radio('Cut')).toHaveFocus();
    expect(radio('Cut')).toHaveAttribute('id', 'symbol');
    await user.keyboard('{ArrowRight}');
    expect(value.value).toBe('DRY');
    expect(radio('Dry')).toHaveFocus();
    expect(document.getElementById('symbol')).toBe(radio('Dry'));
    expect(blurs()).toBe(0);
    await user.tab();
    expect(screen.getByRole('button', { name: 'Elsewhere' })).toHaveFocus();
    expect(blurs()).toBe(1);
  });

  it('W00.7: without a valid choice the first symbol carries the field id; messages describe the group', () => {
    renderChoice('', { errors: [{ code: 'REQUIRED', message: 'Please choose.' }], class: 'passed-class', title: 'stray' });
    expect(document.getElementById('symbol')).toBe(radio('Cook'));
    const group = screen.getByRole('radiogroup', { name: 'Symbol' });
    expect(group).toHaveAttribute('aria-invalid', 'true');
    expect(group).toHaveAccessibleDescription('Please choose.');
    expect(document.querySelector('.passed-class')).toHaveClass('ui-icon-choice');
    expect(document.querySelector('[title="stray"]')).toBeNull();
  });

  it('W09.1: the pointer shows that a symbol can be pressed, also over the icon, which lies above the radio button', () => {
    const source = readFileSync(resolve(process.cwd(), 'src/shared/ui/UiIconChoice.vue'), 'utf8');
    expect(source).toMatch(/\.ui-icon-choice__option\s*\{[^}]*cursor:\s*pointer;/);
  });
});
