import { render, screen } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { defineComponent, h, shallowRef } from 'vue';
import { ApiError, ErrorCode, type StockEntryResponse } from '@/api';
import { appI18n, textKey } from '@/shared/i18n';
import { required } from '@/shared/form';
import { installUiKit } from '@/shared/ui';
import { setUpApp } from '@/test/app';
import { onPage, pageBecomes } from '@/test/events';
import { jsonResponse } from '@/test/fakeServer';
import { problem } from '@/test/masterData/masterDataServer';
import { shippedTexts } from '@/test/shippedTexts';
import type { BookingResult } from '../requests';
import { stockChanged } from '../stockRevision';
import AmountFields from './AmountFields.vue';
import { EMPTY_HEAD, type BookingHeadValues } from './bookingHead';
import BookingFields from './BookingFields.vue';
import EffectList from './EffectList.vue';
import { useChangeTexts } from './changeTexts';
import { useEntryBooking, type EntryBooking } from './entryBooking';
import { useSeenEntry } from './seenEntry';
import EntrySummary from './EntrySummary.vue';

interface Values extends BookingHeadValues {
  entries: { id: string; version: string; amount: string; unit: string }[];
}
const GRAM = { id: 1, name: 'Gram', namePlural: 'Grams', abbreviation: 'g', decimals: 0, kind: 'WEIGHT' as const };
const FRIDGE = { id: 1, name: 'Fridge' };
const JAM: StockEntryResponse = { id: 9, version: 3, product: { id: 2, name: 'Jam' }, stockAmount: { amount: 200, unit: GRAM }, location: FRIDGE,
  opened: true, createdAt: '2026-12-01T08:00:00Z', purchasedOn: '2026-12-01', dueDate: '2027-01-02', chillFrom: '2027-01-01', containerType: { id: 1, name: 'Jar' }, note: 'left shelf',
  store: { id: 1, name: 'Market' }, state: { id: 1, name: 'cooked', color: '#112233' } };
type Answer = () => Response | Promise<Response>;

/** The smallest booking about one entry, as a merge or a state change builds it from the shared parts. */
async function renderForm({ answer = () => jsonResponse(JAM), isApplicable, whole = false, unnamed = false }: {
  answer?: Answer;
  isApplicable?: (entry: StockEntryResponse) => boolean;
  /** The form holds everything there is, so it can be booked without input. */
  whole?: boolean;
  /** The request does not name the version, as that of a state change. */
  unnamed?: boolean;
} = {}) {
  let answers = answer;
  const { pinia, server } = setUpApp({ before: (fake) => fake
    .on('GET', '/api/v1/booking-types', () => jsonResponse({ content: [] }))
    .on('GET', '/api/v1/stock-entries/9', () => answers()) });
  appI18n.global.setLocaleMessage('en', Object.fromEntries(shippedTexts('en')));
  const send = vi.fn<(body: object) => Promise<BookingResult>>().mockResolvedValue({});
  let subject: EntryBooking<Values> | undefined;
  render(defineComponent({ setup() {
    const made = useEntryBooking<Values, object>({ kind: 'merge', type: 'MERGE', entry: JAM, firstField: 'entries[0].amount',
      initial: { ...EMPTY_HEAD, entries: [{ id: '', version: '', amount: '', unit: '' }] },
      taken: ({ id, version, stockAmount: { unit } }) => [{ path: 'entries[0].id', value: String(id) }, { path: 'entries[0].version', value: String(version) },
        { path: 'entries[0].unit', value: String(unit.id) }, ...(whole ? [{ path: 'entries[0].amount', value: '200' }] : [])],
      rules: { 'entries[].amount': [required()] }, labels: { 'entries[].amount': textKey('web.booking.amount.amount') },
      ...(isApplicable === undefined ? {} : { isApplicable }),
      request: ({ entries }) => ({ entries }), send, events: { booked: vi.fn(), changed: vi.fn() } });
    subject = made;
    if (unnamed) {
      useSeenEntry(made.booking, { seen: made.seen, refresh: made.refresh, changed: stockChanged });
    }
    const { form } = made.booking;
    return () => h('main', h(BookingFields, { booking: made.booking, bookLabel: 'Book', incomplete: !made.isBookable.value }, () => [
      h(EntrySummary, { entry: made.entry, nextField: made.booking.frameId }),
      made.isBookable.value ? h(AmountFields, { amount: form.bind<string>('entries[0].amount'), unit: form.bind<string>('entries[0].unit'), units: [GRAM] }) : undefined]));
  } }), { global: { plugins: [pinia, appI18n, { install: installUiKit }] } });
  await pageBecomes(() => expect(screen.getByRole('textbox', { name: 'Amount' })).toHaveFocus());
  return { user: userEvent.setup(), send, server, subject: subject as unknown as EntryBooking<Values>, answerWith: (next: Answer) => {
    answers = next;
    stockChanged();
  } };
}
const amount = () => screen.queryByRole('textbox', { name: 'Amount' });
const versionOf = ({ booking }: EntryBooking<Values>) => booking.form.values.entries[0]?.version;

describe('a booking about one entry (W03.7, FM-BK-16, D59)', () => {
  it('W03.7: shows everything that tells the entry apart, and takes its version', async () => {
    const { subject } = await renderForm();
    const shown = screen.getByRole('group', { name: 'Stock entry' });
    for (const part of ['Jam', 'Fridge', 'cooked', 'Opened', 'bought 12/01/2026', 'Market', 'due 01/02/2027', '01/01/2027', 'Jar', 'left shelf']) {
      expect(shown).toHaveTextContent(new RegExp(part, 'i'));
    }
    expect(versionOf(subject)).toBe('3');
    expect(subject.booking.form.dirty.value).toBe(false);
  });

  it('D59: without input the form follows the entry; with input it keeps the version it was entered against', async () => {
    const { user, subject, answerWith } = await renderForm();
    answerWith(() => jsonResponse({ ...JAM, version: 4 }));
    await pageBecomes(() => expect(versionOf(subject)).toBe('4'));
    await user.type(amount() as HTMLElement, '5');
    answerWith(() => jsonResponse({ ...JAM, version: 5, note: 'moved' }));
    await onPage(() => screen.queryByText(/moved/));
    expect(versionOf(subject)).toBe('4');
  });

  it('D59, Q-UX-1: an entry used up or gone leaves nothing to fill in, and the frame has the focus', async () => {
    const { subject, answerWith } = await renderForm();
    answerWith(() => jsonResponse({ ...JAM, version: 4, closedAt: '2026-12-26T12:00:00Z' }));
    await onPage(() => screen.queryByText(/has been used up in the meantime/));
    expect(amount()).toBeNull();
    await pageBecomes(() => expect(document.getElementById(subject.booking.frameId)).toHaveFocus());
    answerWith(() => problem(404, 'NOT_FOUND'));
    await onPage(() => screen.queryByText('This stock entry no longer exists.'));
  });

  it('FM-BK-6: what was sent without an answer keeps its version, also when nothing was entered and the entry has changed', async () => {
    const { user, send, subject, answerWith } = await renderForm({ whole: true });
    send.mockRejectedValueOnce(new ApiError(0, ErrorCode.NETWORK, '', []));
    await user.click(screen.getByRole('button', { name: 'Book' }));
    await onPage(() => screen.queryByText(/Nobody knows whether this was booked/));
    answerWith(() => jsonResponse({ ...JAM, version: 4, note: 'moved' }));
    await onPage(() => screen.queryByText(/moved/));
    await user.click(screen.getByRole('button', { name: 'Book' }));
    await pageBecomes(() => expect(send).toHaveBeenCalledTimes(2));
    expect(send.mock.calls[1]?.[0]).toEqual(send.mock.calls[0]?.[0]);
    expect(subject.booking.form.dirty.value).toBe(false);
  });

  it('D59, D66: where the request names no version, a press reads the entry: changed by others, nothing is booked until that was seen', async () => {
    const { user, send, subject, answerWith } = await renderForm({ unnamed: true });
    await user.type(amount() as HTMLElement, '5');
    answerWith(() => jsonResponse({ ...JAM, version: 4, note: 'moved' }));
    await onPage(() => screen.queryByText(/moved/));
    await user.click(screen.getByRole('button', { name: 'Book' }));
    await onPage(() => screen.queryByText(/the stock entry has changed in the meantime/));
    expect(send).not.toHaveBeenCalled();
    expect([versionOf(subject), subject.booking.form.values.entries[0]?.amount]).toEqual(['4', '5']);
    await user.click(screen.getByRole('button', { name: 'Book' }));
    await pageBecomes(() => expect(send).toHaveBeenCalledTimes(1));
  });

  it('D59: changed by others, but not read again: that is said, not that it is shown; the next press tries again', async () => {
    const { user, send, server } = await renderForm({ unnamed: true });
    await user.type(amount() as HTMLElement, '5');
    let readings = 0;
    server.on('GET', '/api/v1/stock-entries/9', () => (++readings === 1 ? jsonResponse({ ...JAM, version: 4 }) : problem(503, 'UNAVAILABLE')));
    await user.click(screen.getByRole('button', { name: 'Book' }));
    await onPage(() => screen.queryByText(/how it is now could not be loaded/));
    expect(screen.queryByText(/It is shown as it is now/)).toBeNull();
    server.on('GET', '/api/v1/stock-entries/9', () => jsonResponse({ ...JAM, version: 4 }));
    await user.click(screen.getByRole('button', { name: 'Book' }));
    await onPage(() => screen.queryByText(/It is shown as it is now/));
    expect(send).not.toHaveBeenCalled();
  });

  it('D59: a state that cannot be read is said; what was known stays and can be read again', async () => {
    const { user, answerWith, subject } = await renderForm();
    let isDown = true;
    answerWith(() => (isDown ? problem(500, 'INTERNAL_ERROR') : jsonResponse({ ...JAM, version: 7 })));
    await onPage(() => screen.queryByText(/could not be loaded/));
    expect(amount()).toBeInTheDocument();
    isDown = false;
    await user.click(screen.getByRole('button', { name: /again/i }));
    await pageBecomes(() => expect(versionOf(subject)).toBe('7'));
  });

  it('Q-UX-1: a state about which there is nothing to book takes the fields away, but not the focus', async () => {
    const { subject, answerWith } = await renderForm({ isApplicable: ({ dueDate }) => dueDate !== undefined });
    const never = Object.fromEntries(Object.entries(JAM).filter(([key]) => key !== 'dueDate'));
    answerWith(() => jsonResponse(never));
    await pageBecomes(() => expect(amount()).toBeNull());
    await pageBecomes(() => expect(document.getElementById(subject.booking.frameId)).toHaveFocus());
  });
});

describe('a booking that is possible again (W03.7)', () => {
  it('D59: whatever made it impossible, the form then holds the entry again', async () => {
    const isPossible = shallowRef(true);
    const { subject } = await renderForm({ isApplicable: () => isPossible.value });
    isPossible.value = false;
    await pageBecomes(() => expect(amount()).toBeNull());
    isPossible.value = true;
    await onPage(amount);
    expect(versionOf(subject)).toBe('3');
  });
});

describe('what a booking changes, in words (D57)', () => {
  function textsOf(change: Parameters<ReturnType<typeof useChangeTexts>['changes']>[0]): string[] {
    const { pinia } = setUpApp();
    appI18n.global.setLocaleMessage('en', Object.fromEntries(shippedTexts('en')));
    render(defineComponent({ setup() {
      const { changes } = useChangeTexts();
      return () => h(EffectList, { label: 'Effect', sentences: changes(change) });
    } }), { global: { plugins: [pinia, appI18n] } });
    return screen.queryAllByRole('listitem').map(({ textContent }) => textContent);
  }

  it('D57: only what changes is said', () => {
    expect(textsOf({ location: FRIDGE, locationFrom: FRIDGE, dueDate: '2027-01-02', dueDateOld: '2027-01-02', freezing: false })).toEqual([]);
  });

  it('FM-BK-12, D57: place, freezer and dates; no date is "none"', () => {
    expect(textsOf({ location: { id: 2, name: 'Freezer' }, locationFrom: FRIDGE, freezing: true, dueDateOld: '2027-01-02', chillFrom: '2027-01-01' })).toEqual([
      'Moves it from Fridge to Freezer', 'It is frozen by this', 'Due date: 01/02/2027 before, none afterwards', 'Chill from: none before, 01/01/2027 afterwards']);
  });

  it('Q-UX-1: what is announced has one mark at the end of every sentence, whatever its text ends with', async () => {
    const { pinia } = setUpApp();
    const { container } = render(EffectList, { props: { label: 'Effect', sentences: ['No price.', 'Moves it', 'Is it frozen?', 'Used up'] }, global: { plugins: [pinia, appI18n] } });
    await pageBecomes(() => expect(container.querySelector('[aria-live]')).toHaveTextContent(/^No price\. Moves it\. Is it frozen\? Used up\.$/));
  });
});
