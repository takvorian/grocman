import { createEvent, fireEvent, render, screen } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { defineComponent, h } from 'vue';
import type { BookingResult, BookingStart } from '../requests';
import type { StoredText } from '@/shared/form';
import { clearPageNotices, pageNotices } from '@/shared/composables/pageNotices';
import { appI18n, textKey } from '@/shared/i18n';
import { installUiKit } from '@/shared/ui';
import { setUpApp } from '@/test/app';
import { onPage, pageBecomes } from '@/test/events';
import { jsonResponse } from '@/test/fakeServer';
import { simulateKeys } from '@/test/products/scannerKeys';
import { shippedTexts } from '@/test/shippedTexts';
import AmountFields from './AmountFields.vue';
import { AMOUNT_RULES } from './amounts';
import BookingFields from './BookingFields.vue';
import { EMPTY_HEAD } from './bookingHead';
import BookingHeadFields from './BookingHeadFields.vue';
import { useProductBooking, type ProductBooking, type ProductBookingValues } from './productBooking';

interface Values extends ProductBookingValues {
  lines: { amount: string; unit: string }[];
}
const GRAM = { id: 1, name: 'Gram', namePlural: 'Grams', abbreviation: 'g', decimals: 0, kind: 'WEIGHT' as const };
const JAM = { id: 2, name: 'Jam', stockUnit: GRAM };
const QUICK = { id: 'quick', label: '200 g', amount: '200', unitId: '1' };

afterEach(() => vi.restoreAllMocks());

/** The smallest form of a booking, as a later dialog builds it from the shared parts. */
function renderForm(start: BookingStart = {}, furtherScan?: (code: string) => Promise<StoredText | undefined>) {
  const { pinia } = setUpApp({ before: (server) => server
    .on('GET', '/api/v1/booking-types', () => jsonResponse({ content: [] }))
    .on('GET', '/api/v1/products/2', () => jsonResponse({ ...JAM, version: 1, kind: 'FOOD', active: true, stockTracked: true }))
    .on('GET', '/api/v1/stock-entries', () => jsonResponse({ content: [], page: 0, size: 200, totalElements: 0 })) });
  appI18n.global.setLocaleMessage('en', Object.fromEntries(shippedTexts('en')));
  const send = vi.fn<(body: object) => Promise<BookingResult>>().mockResolvedValue({});
  const heard = { scan: vi.fn(), cancel: vi.fn(), booked: vi.fn() };
  let subject: ProductBooking<Values> | undefined;
  const Form = defineComponent({ setup() {
    const made = useProductBooking<Values, object>({ kind: 'transfer', type: 'TRANSFER', start,
      initial: { ...EMPTY_HEAD, productId: '', lines: [{ amount: '', unit: '' }] },
      begin: ({ stockUnit }) => ({ lines: [{ amount: '', unit: String(stockUnit.id) }] }), firstField: () => 'lines[0].amount', rules: { 'lines[].amount': AMOUNT_RULES },
      request: ({ lines }) => ({ lines }), send, events: { booked: heard.booked, changed: vi.fn() } });
    subject = made;
    const { form } = made.booking;
    return () => h('main', h(BookingFields, { booking: made.booking, bookLabel: 'Book', given: made.given.value, furtherScan, onScan: heard.scan, onCancel: heard.cancel }, () => [
      h(AmountFields, { amount: form.bind<string>('lines[0].amount'), unit: form.bind<string>('lines[0].unit'), units: [GRAM], quickAmounts: [QUICK],
        onQuick: ({ amount }: typeof QUICK) => form.set('lines[0].amount', amount) }),
      h(BookingHeadFields, { booking: made.booking })]));
  } });
  const { unmount } = render(Form, { global: { plugins: [pinia, appI18n, { install: installUiKit }] } });
  return { user: userEvent.setup(), unmount, send, heard, subject: () => subject as ProductBooking<Values> };
}
const amount = () => screen.getByRole('textbox', { name: 'Amount' });

describe('the frame and the fields of a booking (W19, W04.4)', () => {
  it('W19.1, W19.2: a quick amount only fills in the field; the button books; then no product is chosen', async () => {
    const { user, send, heard, subject } = renderForm();
    await subject().choose(JAM);
    await pageBecomes(() => expect(screen.getByRole('combobox', { name: 'Unit' })).toHaveValue('1'));
    expect(subject().booking.form.dirty.value).toBe(false);
    await user.click(screen.getByRole('button', { name: '200 g' }));
    expect(amount()).toHaveValue('200');
    await pageBecomes(() => expect(screen.getByRole('button', { name: '200 g' })).toHaveAttribute('aria-pressed', 'true'));
    expect(send).not.toHaveBeenCalled();
    await user.click(screen.getByRole('button', { name: 'Book' }));
    await pageBecomes(() => expect(heard.booked).toHaveBeenCalledTimes(1));
    expect(send.mock.calls[0]?.[0]).toEqual({ lines: [{ amount: '200', unit: '1' }] });
    expect(subject().product.chosen.value).toBeUndefined();
    expect(subject().booking.form.values.productId).toBe('');
  });

  it('W19.1, FM-QR-2: a page opened for a product takes scans again once that product was booked', async () => {
    const { user, heard } = renderForm({ product: { ...JAM, kind: 'FOOD' } });
    const keys = simulateKeys();
    keys.likeScanner();
    await user.keyboard('4001234567893{Enter}');
    await onPage(() => screen.queryByText(/4001234567893/));
    expect(heard.scan).not.toHaveBeenCalled();
    keys.likePerson();
    await user.type(amount(), '5');
    await user.click(screen.getByRole('button', { name: 'Book' }));
    await pageBecomes(() => expect(heard.booked).toHaveBeenCalledTimes(1));
    keys.likeScanner();
    await user.keyboard('4001234567893{Enter}');
    expect(heard.scan).toHaveBeenCalledExactlyOnceWith('4001234567893');
  });

  it('W19: an amount of 0 or none is refused at its field; "cancel" is told to the page', async () => {
    const { user, send, heard } = renderForm();
    await user.type(amount(), '0');
    await user.click(screen.getByRole('button', { name: 'Book' }));
    await pageBecomes(() => expect(amount()).toBeInvalid());
    expect(send).not.toHaveBeenCalled();
    await user.click(screen.getByRole('button', { name: 'Cancel' }));
    expect(heard.cancel).toHaveBeenCalledTimes(1);
  });

  it('W04.4, FM-QR-2: a scan is handed on while nothing is entered, else it is said to be unused; Enter never books', async () => {
    const { user, send, heard } = renderForm();
    const keys = simulateKeys();
    keys.likeScanner();
    amount().focus();
    await user.keyboard('4001234567893{Enter}');
    expect(heard.scan).toHaveBeenCalledExactlyOnceWith('4001234567893');
    expect(amount()).toHaveValue('');
    keys.likePerson();
    await user.type(amount(), '5');
    await user.keyboard('{Enter}');
    keys.likeScanner();
    await user.keyboard('4001234567893{Enter}');
    await onPage(() => screen.queryByText(/4001234567893/));
    expect(amount()).toHaveValue('5');
    expect(heard.scan).toHaveBeenCalledTimes(1);
    expect(send).not.toHaveBeenCalled();
  });

  it('FM-BK-6: while a booking is sent each way into the form is closed by itself, and a scan is said to be unused', async () => {
    const { user, send, heard, subject } = renderForm();
    await subject().choose(JAM);
    await user.type(amount(), '5');
    let answer: (result: BookingResult) => void = () => undefined;
    send.mockImplementationOnce(() => new Promise((resolve) => { answer = resolve; }));
    await user.click(screen.getByRole('button', { name: 'Book' }));
    await pageBecomes(() => expect(send).toHaveBeenCalledTimes(1));
    const unit = screen.getByRole<HTMLSelectElement>('combobox', { name: 'Unit' });
    const quick = screen.getByRole('button', { name: '200 g' });
    const isRefused = async (element: Element, event: Event): Promise<boolean> => {
      await fireEvent(element, event);
      return event.defaultPrevented;
    };
    expect(await isRefused(amount(), createEvent('beforeinput', amount(), { bubbles: true, cancelable: true }))).toBe(true);
    expect(await isRefused(unit, createEvent.mouseDown(unit))).toBe(true);
    expect(await isRefused(unit, createEvent.keyDown(unit, { key: 'k' }))).toBe(true);
    expect(await isRefused(unit, createEvent.keyDown(unit, { key: 'Tab' }))).toBe(false);
    await fireEvent.click(quick);
    expect(subject().booking.form.values.lines[0]?.amount).toBe('5');
    (amount() as HTMLInputElement).value = '6'; // what cannot be refused
    fireEvent.input(amount()).catch(() => undefined);
    expect(amount()).toHaveValue('5');
    unit.selectedIndex = -1;
    fireEvent.change(unit).catch(() => undefined);
    expect(unit).toHaveValue('1');
    expect(subject().booking.form.values.lines[0]).toEqual({ amount: '5', unit: '1' });
    simulateKeys().likeScanner();
    await user.keyboard('4001234567893{Enter}');
    const unused = 'The scanned code 4001234567893 was not used because a booking was just being sent. Please scan it again.';
    await onPage(() => screen.queryByText(unused));
    expect(heard.scan).not.toHaveBeenCalled();
    answer({});
    await pageBecomes(() => expect(heard.booked).toHaveBeenCalledTimes(1));
    expect(screen.getByText(unused)).toBeInTheDocument(); // the end of the booking does not take it away
    await user.click(screen.getByRole('button', { name: /Dismiss|Close/ }));
    expect(screen.queryByText(unused)).toBeNull();
  });

  it('W04.4, W19.5: a scan dropped by a booking whose dialog closes with it is said in the notice area', async () => {
    const { user, send, unmount } = renderForm({ product: { ...JAM, kind: 'FOOD' } });
    send.mockReturnValueOnce(new Promise(() => undefined));
    await user.type(amount(), '5');
    await user.click(screen.getByRole('button', { name: 'Book' }));
    simulateKeys().likeScanner();
    await user.keyboard('4001234567893{Enter}');
    unmount();
    expect(pageNotices().value.map(({ message }) => message)).toEqual([{ key: 'web.booking.form.scanWhileSending', args: ['4001234567893'] }]);
    clearPageNotices();
  });

  it('W19.5: a form with lines decides about every scan, also with input; one after another, and says what it did', async () => {
    const answers: ((said: StoredText | undefined) => void)[] = [];
    const further = vi.fn<(code: string) => Promise<StoredText | undefined>>(() => new Promise((resolve) => { answers.push(resolve); }));
    const { user, heard, subject } = renderForm({ product: { ...JAM, kind: 'FOOD' } }, further);
    await pageBecomes(() => expect(amount()).toHaveFocus());
    await user.type(amount(), '5');
    const keys = simulateKeys();
    keys.likeScanner();
    await user.keyboard('4001234567893{Enter}');
    await user.keyboard('4001234567894{Enter}');
    keys.likePerson();
    await pageBecomes(() => expect(further).toHaveBeenCalledTimes(1));
    answers[0]?.({ key: textKey('web.booking.product.unknownBarcode'), args: ['4001234567893'] });
    await onPage(() => screen.queryByText('No product has the barcode 4001234567893.'));
    await pageBecomes(() => expect(further).toHaveBeenLastCalledWith('4001234567894'));
    answers[1]?.(undefined);
    await pageBecomes(() => expect(screen.queryByText(/No product has/)).toBeNull());
    expect(heard.scan).not.toHaveBeenCalled();
    expect(subject().booking.form.values.lines[0]?.amount).toBe('5');
  });
});
