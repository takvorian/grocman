import { render, screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { computed, h } from 'vue';
import type { StockEntryResponse } from '@/api';
import { appI18n } from '@/shared/i18n';
import { installUiKit, UiDateTimeField, UiRadioGroup } from '@/shared/ui';
import { setUpApp } from '@/test/app';
import { shippedTexts } from '@/test/shippedTexts';
import { plain } from '@/test/pageActions';
import { amountInput, amountRequest, exactly } from './amounts';
import { requestedProduct } from './bookedProduct';
import { stillInStock, useEntryOptions } from './entries';
import EntryChoice from './EntryChoice.vue';
import ShortageNote from './ShortageNote.vue';

const GRAM = { id: 1, name: 'Gram', namePlural: 'Grams', abbreviation: 'g', decimals: 0 };
const JAR = { id: 9, name: 'Jar', namePlural: 'Jars', abbreviation: 'jar', decimals: 2 };
const entry = (id: number, more: Partial<StockEntryResponse> = {}): StockEntryResponse => ({ id, version: 1, product: { id: 2, name: 'Jam' },
  stockAmount: { amount: 300, unit: GRAM }, location: { id: 1, name: 'Pantry' }, opened: false, createdAt: '2026-12-01T08:00:00Z', ...more });

beforeEach(() => {
  setUpApp();
  appI18n.global.setLocaleMessage('en', Object.fromEntries(shippedTexts('en')));
});
const shown = (component: Parameters<typeof render>[0], props: object, slots = {}) =>
  render(component, { props, slots, global: { plugins: [appI18n, { install: installUiKit }] } });

describe('amounts of a booking (W19.2, FM-U-5)', () => {
  it('FM-U-5: a usable amount becomes amount and unit id; what the rules refuse is no request', () => {
    expect(amountRequest({ amount: '1.25', unit: '9' })).toEqual({ amount: 1.25, unit: '9' });
    for (const input of [['', '9'], ['0', '9'], ['1.23456', '9'], ['x', '9'], ['1', '']]) {
      expect(amountRequest({ amount: input[0] ?? '', unit: input[1] ?? '' })).toBeUndefined();
    }
  });

  it('D58: amounts of the server go back unchanged', () => {
    expect(amountInput({ amount: 0.0001, unit: GRAM })).toEqual({ amount: '0.0001', unit: '1' });
    expect(exactly({ amount: 0.0001, unit: GRAM })).toEqual({ amount: 0.0001, unit: '1' });
  });
});

describe('product and entries (W19.1, FM-S-4)', () => {
  it('W19.1: the product of a request is that of its entry', () => {
    expect(requestedProduct({})).toBeUndefined();
    expect(requestedProduct({ entry: { entry: entry(4) } as never })).toEqual({ id: 2, name: 'Jam', stockUnit: GRAM });
    expect(requestedProduct({ product: { id: 3, name: 'Tea', kind: 'FOOD', stockUnit: JAR } })).toEqual({ id: 3, name: 'Tea', stockUnit: JAR });
  });

  it('FM-S-4: the order of the preview comes first, the other entries follow once', () => {
    const options = useEntryOptions(() => [{ entry: entry(3) }, { entry: entry(1) }], () => [entry(1), entry(2), entry(3)]);
    expect(computed(() => options.value.map((option) => option.entry.id)).value).toEqual([3, 1, 2]);
  });

  it('W19: an entry that is no longer in stock is refused, but only once the entries are known', () => {
    const rule = (entries: StockEntryResponse[] | undefined, isRepeat = false) => stillInStock(() => entries, () => isRepeat);
    expect(rule(undefined)('4')).toBeUndefined();
    expect(rule([entry(4)])('4')).toBeUndefined();
    expect(rule([entry(4)])('')).toBeUndefined();
    expect(rule([entry(5)])('4')).toMatchObject({ code: 'UNAVAILABLE' });
    expect(rule([entry(5)], true)('4')).toBeUndefined(); // what had no answer is repeated as it was
  });

  it('W19.2, FM-U-8, D35: an entry is told apart by place, state, amount with its second unit and date', () => {
    shown(EntryChoice, { id: 'entry', label: 'Entry', modelValue: '1', dueType: 'BEST_BEFORE', options: [
      { entry: entry(1, { state: { id: 1, name: 'cooked', color: '#112233' }, opened: true, dueDate: '2020-01-02', purchasedOn: '2020-01-01',
        store: { id: 1, name: 'ALDI' }, stockAmount: { amount: 300, unit: GRAM, second: { amount: 1.5, unit: JAR } } }),
      taken: { amount: 100, unit: GRAM }, rest: { amount: 200, unit: GRAM } }, { entry: entry(2) }] });
    expect(screen.getAllByRole('radio').map((radio) => plain(radio.closest('label')?.textContent).replace(/\s+/g, ' '))).toEqual([
      'Pantry · cooked · opened · bought 01/01/2020 · ALDI 300 g (1.5 jar) due 01/02/2020 date passed 100 g taken, 200 g stays',
      'Pantry 300 g never expires']);
  });

  it('D58: a shortage in the words of the preview, of further entries and of a refusal; nothing is offered when nothing is there', async () => {
    const taken = vi.fn();
    const available = { amount: 100, unit: GRAM };
    const view = shown(ShortageNote, { line: 'lines[1]', shortage: { available, missing: { amount: 50, unit: GRAM } }, canTake: true, onTake: taken });
    expect(plain(screen.getByRole('status').textContent)).toBe('Not enough in stock: 100 g available, 50 g missing.');
    await userEvent.setup().click(screen.getByRole('button'));
    expect(taken).toHaveBeenCalledExactlyOnceWith('lines[1]', available);
    await view.rerender({ further: true });
    expect(plain(screen.getByRole('status').textContent)).toContain('the other entries have 100 g');
    await view.rerender({ further: false, refused: true, shortage: { available: { amount: 0, unit: GRAM }, requested: { amount: 50, unit: GRAM },
      inOtherStates: { amount: 7, unit: GRAM } } });
    expect(plain(screen.getByRole('status').textContent)).toBe('Not enough in stock: 50 g requested, 0 g available.');
    expect(screen.getByText(/In other states/)).toBeInTheDocument();
    expect(screen.queryByRole('button')).toBeNull();
    await view.rerender({ refused: false, shortage: { available, requested: available } });
    expect(screen.queryByRole('status')).toBeNull();
  });
});

describe('fields for bookings', () => {
  it('Q-UX-1: a radio group is one stop of Tab, moves with the arrow keys and tells when it is left', async () => {
    const user = userEvent.setup();
    const changed = vi.fn();
    const blurred = vi.fn();
    render({ setup: () => () => [h(UiRadioGroup, { id: 'group', label: 'Entry', modelValue: 'b', options: [{ value: 'a' }, { value: 'b' }, { value: 'c' }],
      required: true, errors: [{ code: 'X', message: 'Choose.' }], 'onUpdate:modelValue': changed, onBlur: blurred },
    { option: ({ option }: { option: { value: string } }) => option.value }), h('button', 'next')] },
    { global: { plugins: [appI18n, { install: installUiKit }] } });
    const group = screen.getByRole('radiogroup', { name: 'Entry' });
    expect(group).toHaveAccessibleDescription('Choose.');
    expect(within(group).getByRole('radio', { name: 'b' })).toHaveAttribute('id', 'group');
    await user.tab();
    expect(within(group).getByRole('radio', { name: 'b' })).toHaveFocus();
    await user.keyboard('{ArrowDown}');
    expect(changed).toHaveBeenLastCalledWith('c');
    expect(blurred).not.toHaveBeenCalled();
    await user.tab();
    expect(blurred).toHaveBeenCalledTimes(1);
  });

  it('D52: a date typed without a time is told from an empty field', async () => {
    const changed = vi.fn();
    shown(UiDateTimeField, { id: 'time', label: 'Time', hint: 'Empty: now', modelValue: '', 'onUpdate:modelValue': changed });
    const input = screen.getByLabelText<HTMLInputElement>('Time');
    expect(input).toHaveAccessibleDescription('Empty: now');
    await userEvent.setup().type(input, '2026-12-25T18:30');
    expect(changed).toHaveBeenLastCalledWith('2026-12-25T18:30');
    Object.defineProperty(input, 'validity', { value: { badInput: true } });
    input.dispatchEvent(new Event('blur'));
    expect(changed).toHaveBeenLastCalledWith('INCOMPLETE');
  });
});
