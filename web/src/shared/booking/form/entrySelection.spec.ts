import { render, screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { defineComponent, h, nextTick, shallowRef } from 'vue';
import { ApiError, ErrorCode, type StockEntryResponse } from '@/api';
import { appI18n } from '@/shared/i18n';
import { installUiKit } from '@/shared/ui';
import { setUpApp } from '@/test/app';
import { pageBecomes } from '@/test/events';
import { jsonResponse } from '@/test/fakeServer';
import { shippedTexts } from '@/test/shippedTexts';
import type { BookingResult } from '../requests';
import { useBookingForm, type BookingForm } from './bookingForm';
import { EMPTY_HEAD } from './bookingHead';
import { useDueDateChoice, type DueDateChoiceValues, type DueDateRule } from './dueDateChoice';
import DueDateChoice from './DueDateChoice.vue';
import EntriesChoice from './EntriesChoice.vue';
import { conflictOfEntries, fieldOfEntries, seenEntries, useEntrySelection, type EntrySelection, type EntrySelectionValues } from './entrySelection';

type Values = EntrySelectionValues & DueDateChoiceValues;
const GRAM = { id: 1, name: 'Gram', namePlural: 'Grams', abbreviation: 'g', decimals: 0, kind: 'WEIGHT' } as const;
const jam = (id: number, place: string, more: Partial<StockEntryResponse> = {}): StockEntryResponse => ({ id, version: 3, product: { id: 2, name: 'Jam' },
  stockAmount: { amount: 200, unit: GRAM }, location: { id, name: place }, opened: false, createdAt: '2026-12-01T08:00:00Z', ...more });
const COOKED = { state: { id: 1, name: 'cooked', color: '#112233' } };
const stale = (...indexes: number[]) => new ApiError(409, ErrorCode.CONCURRENT_MODIFICATION, 'changed',
  indexes.map((index) => ({ field: `entries[${index}].version`, code: 'CONCURRENT_MODIFICATION', message: '' })));

/** The smallest booking about several entries. */
function renderSelection(entries: StockEntryResponse[] | undefined, entryIds: string[] = [], rule: DueDateRule = 'EARLIEST') {
  const { pinia } = setUpApp({ before: (server) => server.on('GET', '/api/v1/booking-types', () => jsonResponse({ content: [] })) });
  appI18n.global.setLocaleMessage('en', Object.fromEntries(shippedTexts('en')));
  const known = shallowRef(entries);
  const send = vi.fn<(body: object) => Promise<BookingResult>>().mockResolvedValue({});
  let made: { booking: BookingForm<Values>; selection: EntrySelection } | undefined;
  render(defineComponent({ setup() {
    const booking: BookingForm<Values> = useBookingForm<Values, object>({ kind: 'merge', type: 'MERGE', send,
      initial: { ...EMPTY_HEAD, entryIds, versions: {}, dueDateRule: rule, dueDate: '' }, rules: { entryIds: [(ids) => selection.check(ids)] },
      fieldOf: fieldOfEntries, conflictText: conflictOfEntries, refused: (error) => selection.refused(error),
      request: (values) => ({ entries: seenEntries(values) }), refresh: () => Promise.resolve(undefined), events: { booked: vi.fn(), changed: vi.fn() } });
    const selection: EntrySelection = useEntrySelection(booking, () => known.value);
    useDueDateChoice(booking);
    made = { booking, selection };
    return () => [h(EntriesChoice, { ...booking.form.bind<string[]>('entryIds'), label: 'Entries', options: selection.options.value }),
      h(DueDateChoice, { rule: booking.form.bind('dueDateRule'), date: booking.form.bind('dueDate'), earliest: '2026-12-20', latest: undefined })];
  } }), { global: { plugins: [pinia, appI18n, { install: installUiKit }] } });
  return { user: userEvent.setup({ delay: null }), known, send, ...made as unknown as NonNullable<typeof made> };
}
const box = (name: RegExp) => screen.getByRole('checkbox', { name });

describe('several entries of one product (W20.3, FM-BK-14)', () => {
  it('FM-BK-14: only entries of one state go together; one without a partner cannot be chosen; each says why', async () => {
    const { user, booking, selection } = renderSelection([jam(1, 'Pantry'), jam(2, 'Cellar'), jam(3, 'Fridge', COOKED), jam(4, 'Garage', COOKED), jam(5, 'Attic', { state: { id: 9, name: 'dried', color: '#112233' } })]);
    expect(box(/Attic.*no other stock entry in the same state/)).toBeDisabled();
    expect(selection.isPossible.value).toBe(true);
    await user.click(box(/Cellar/));
    expect(box(/Fridge.*it is in another state/)).toBeDisabled();
    await user.click(box(/Pantry/));
    expect(booking.form.values.entryIds).toEqual(['1', '2']); // in the order of the list
    expect(selection.check(['1', '2'])).toBeUndefined();
    expect(selection.check(['1'])).toMatchObject({ code: 'REQUIRED' });
  });

  it('FM-BK-6: each entry goes with the version shown last', async () => {
    const { known, booking } = renderSelection([jam(1, 'Pantry'), jam(2, 'Cellar')], ['1', '2']);
    await nextTick();
    expect(seenEntries(booking.form.values)).toEqual([{ stockEntryId: 1, version: 3 }, { stockEntryId: 2, version: 3 }]);
    known.value = [jam(1, 'Pantry', { version: 7 }), jam(2, 'Cellar')];
    await nextTick();
    expect(seenEntries(booking.form.values)).toEqual([{ stockEntryId: 1, version: 7 }, { stockEntryId: 2, version: 3 }]);
    expect(booking.form.dirty.value).toBe(false);
    expect(seenEntries({ ...booking.form.values, versions: {} })).toBeUndefined();
  });

  it('D59: an entry that is gone stays, said to be gone, until it is taken out', async () => {
    const { user, known, booking, selection } = renderSelection([jam(1, 'Pantry'), jam(2, 'Cellar'), jam(3, 'Garage')], ['1', '2']);
    known.value = [jam(1, 'Pantry'), jam(3, 'Garage')];
    await nextTick();
    expect(box(/Cellar.*No longer in stock/)).toBeChecked();
    expect(selection.check(booking.form.values.entryIds)).toMatchObject({ code: 'UNAVAILABLE' });
    await user.click(box(/Cellar/));
    expect(screen.queryByRole('checkbox', { name: /Cellar/ })).toBeNull();
    expect(box(/Garage/)).toBeEnabled();
  });

  it('FM-BK-14: a chosen entry whose state somebody has changed is refused, but can be taken out', async () => {
    const { user, known, booking, selection } = renderSelection([jam(1, 'Pantry'), jam(2, 'Cellar')], ['1', '2']);
    known.value = [jam(1, 'Pantry'), jam(2, 'Cellar', { version: 4, ...COOKED })];
    await nextTick();
    expect(selection.check(booking.form.values.entryIds)).toMatchObject({ code: 'NOT_USABLE' });
    expect(box(/Cellar.*it is in another state/)).toBeEnabled();
    await user.click(box(/Cellar/));
    expect(selection.isPossible.value).toBe(true);
  });

  it('D61: a conflict marks the entries it names, until the next press, and says that entries have changed', async () => {
    const { booking, send } = renderSelection([jam(1, 'Pantry'), jam(2, 'Cellar')], ['1', '2']);
    send.mockRejectedValueOnce(stale(1));
    await booking.submit();
    await pageBecomes(() => expect(box(/Cellar.*Has changed in the meantime/)).toBeChecked());
    expect(box(/Pantry/)).not.toHaveAccessibleName(/changed/);
    await booking.submit();
    await pageBecomes(() => expect(box(/Cellar/)).not.toHaveAccessibleName(/changed/));
    expect(conflictOfEntries(stale(0))).toBeDefined();
    expect(conflictOfEntries(new ApiError(409, ErrorCode.CONCURRENT_MODIFICATION, '', []))).toBeUndefined();
    expect(['entries[1].stockEntryId', 'entries', 'entriesOther'].map(fieldOfEntries)).toEqual(['entryIds', 'entryIds', 'entriesOther']);
  });

  it('W20.3: without two entries that go together there is nothing to choose; until the entries are known nothing is refused', () => {
    expect(renderSelection([jam(1, 'Pantry'), jam(3, 'Fridge', COOKED)]).selection.isPossible.value).toBe(false);
    const { selection } = renderSelection(undefined, ['1', '2']);
    expect([selection.isPossible.value, selection.check(['1', '2'])]).toEqual([true, undefined]);
  });
});

describe('which due date counts (W20.3, FM-BK-14)', () => {
  const rule = (name: string) => within(screen.getByRole('radiogroup', { name: 'Which due date counts' })).getByRole('radio', { name });
  it('W20.3: entering a date chooses the own one, a rule takes it back', async () => {
    const { user, booking } = renderSelection([]);
    booking.propose('dueDate', '2026-12-20');
    await nextTick();
    expect(rule('The earliest: 12/20/2026')).toBeChecked();
    expect(rule('The latest')).not.toBeChecked(); // its date is not known
    const field = screen.getByLabelText(/^Due date/);
    await user.clear(field);
    await user.type(field, '2027-01-05');
    expect(rule('Another date')).toBeChecked();
    await user.click(rule('The latest'));
    expect(booking.form.values).toMatchObject({ dueDateRule: 'LATEST', dueDate: '2026-12-20' });
    expect(booking.form.holdsInput('dueDate')).toBe(false);
  });
});
