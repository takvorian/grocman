import { fireEvent, render, screen } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { defineComponent, h, ref } from 'vue';
import { contrastRatio, isHexColor, luminance, readableTextColor } from './color';
import { installUiKit } from './install';
import UiColorField from './UiColorField.vue';
import UiColorMarker from './UiColorMarker.vue';

function renderField(initial: string, extra: Record<string, unknown> = {}) {
  const value = ref(initial);
  let blurs = 0;
  const Page = defineComponent({
    setup() {
      return () => h('div', [
        h(UiColorField, {
          id: 'color', label: 'Colour', pickerLabel: 'Pick a colour', modelValue: value.value,
          'onUpdate:modelValue': (next: string) => {
            value.value = next;
          },
          onBlur: () => {
            blurs += 1;
          },
          ...extra,
        }),
        h('button', 'Elsewhere'),
      ]);
    },
  });
  render(Page, { global: { plugins: [{ install: installUiKit }] } });
  return { value, blurs: () => blurs, user: userEvent.setup() };
}

function picker(): HTMLInputElement {
  return screen.getByLabelText('Pick a colour');
}

describe('colour field (W22.2, shared)', () => {
  it('W22.2: the hex text carries the label; the picker has its own name and shows the colour', () => {
    renderField('#C0392B');
    expect(screen.getByRole('textbox', { name: 'Colour' })).toHaveValue('#C0392B');
    expect(picker()).toHaveAttribute('type', 'color');
    expect(picker()).toHaveValue('#c0392b');
  });

  it('W22.2: typing a hex value changes the value; the picker follows once it is a colour', async () => {
    const { user, value } = renderField('#C0392B');
    const text = screen.getByRole('textbox', { name: 'Colour' });
    await user.clear(text);
    await user.type(text, '#12ab');
    expect(value.value).toBe('#12ab');
    expect(picker()).toHaveValue('#c0392b'); // not yet a colour: the last one stays
    await user.type(text, '9f');
    expect(picker()).toHaveValue('#12ab9f');
  });

  it('W22.2: picking a colour writes it in upper case', async () => {
    const { value } = renderField('#C0392B');
    await fireEvent.input(picker(), { target: { value: '#6b8e23' } });
    expect(value.value).toBe('#6B8E23');
    expect(screen.getByRole('textbox', { name: 'Colour' })).toHaveValue('#6B8E23');
  });

  it('W00.7: blur comes once when the focus leaves the field, not when it moves between its parts', async () => {
    const { user, blurs } = renderField('#C0392B');
    await user.click(screen.getByRole('textbox', { name: 'Colour' }));
    picker().focus();
    expect(blurs()).toBe(0);
    await user.click(screen.getByRole('button', { name: 'Elsewhere' }));
    expect(blurs()).toBe(1);
  });

  it('W00.7: messages and the hint describe the text field, which is marked invalid', () => {
    renderField('red', { errors: [{ code: 'PATTERN', message: 'Not a colour.' }], hint: 'As #RRGGBB.' });
    const text = screen.getByRole('textbox', { name: 'Colour' });
    expect(text).toHaveAttribute('aria-invalid', 'true');
    expect(text).toHaveAccessibleDescription('As #RRGGBB. Not a colour.');
    expect(picker()).toHaveValue('#000000');
  });

  it('N9: passes on only class, id, aria-* and data-*', () => {
    renderField('#C0392B', { class: 'passed-class', 'data-passed': 'yes', title: 'stray' });
    expect(document.querySelector('[data-passed="yes"]')).toHaveClass('passed-class', 'ui-color-field');
    expect(document.querySelector('[title="stray"]')).toBeNull();
  });
});

describe('colour marker (FM-K-1, shared)', () => {
  it('FM-K-1: shows the label on the colour with a readable text colour; the label is always written', () => {
    render(UiColorMarker, { props: { color: '#C0392B', label: 'Mould' }, attrs: { 'data-passed': 'yes' } });
    const marker = screen.getByText('Mould');
    expect(marker).toHaveStyle({ backgroundColor: 'rgb(192, 57, 43)', color: 'rgb(255, 255, 255)' });
    expect(marker).toHaveAttribute('data-passed', 'yes');
  });

  it('FM-K-1: a value that is no colour shows the neutral marker', () => {
    render(UiColorMarker, { props: { color: 'red', label: 'Other' } });
    expect(screen.getByText('Other').getAttribute('style') ?? '').toBe('');
  });

  it('Q-UX-6: the text colour reaches at least 4.5:1 on every background colour', () => {
    const samples = ['#FFFFFF', '#000000', '#C0392B', '#6B8E23', '#D98200', '#7A3E8E', '#6B7280', '#F3C623', '#777777',
      '#0000FF', '#00FF00', '#FF0000', '#808080'];
    for (const color of samples) {
      const ratio = contrastRatio(luminance(color), luminance(readableTextColor(color)));
      expect(ratio, color).toBeGreaterThanOrEqual(4.5);
    }
    expect(readableTextColor('#FFFFFF')).toBe('#000000');
    expect(readableTextColor('#000000')).toBe('#ffffff');
  });

  it('API: a colour is # and six hex digits, either case', () => {
    expect(isHexColor('#c0392B')).toBe(true);
    expect(['#c0392', 'c0392b', '#c0392bb', '#ggg000', ''].map(isHexColor)).toEqual([false, false, false, false, false]);
  });
});
