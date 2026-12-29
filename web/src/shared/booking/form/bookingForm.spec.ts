import { flushPromises } from '@vue/test-utils';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { ApiError, ErrorCode, type BookingTypeResponse } from '@/api';
import { appI18n } from '@/shared/i18n';
import { shippedTexts } from '@/test/shippedTexts';
import { setUpApp, withSetup } from '@/test/app';
import { jsonResponse, problemResponse } from '@/test/fakeServer';
import type { BookingResult } from '../requests';
import { useBookingForm, type BookingForm, type BookingNotice } from './bookingForm';
import { EMPTY_HEAD, headRequest, type BookingHeadValues } from './bookingHead';

interface Values extends BookingHeadValues {
  text: string;
  lines: { amount: string; dueDate: string }[];
}
const INITIAL: Values = { ...EMPTY_HEAD, text: '', lines: [{ amount: '', dueDate: '' }] };
const TYPES: BookingTypeResponse[] = [
  { bookingType: 'TRANSFER', keyType: { id: 1, name: 'Why' }, required: false,
    keys: [{ id: 7, name: 'Tidy', color: '#112233', isDefault: false }, { id: 8, name: 'Usual', color: '#112233', isDefault: true }] },
  { bookingType: 'MERGE', required: false, keys: [] },
];

afterEach(() => vi.restoreAllMocks());

async function booking(type: 'TRANSFER' | 'MERGE' = 'TRANSFER') {
  const { server } = setUpApp({ before: (fake) => fake.on('GET', '/api/v1/booking-types', () => jsonResponse({ content: TYPES })) });
  appI18n.global.setLocaleMessage('en', Object.fromEntries(shippedTexts('en')));
  const send = vi.fn<(body: object, headers: object) => Promise<BookingResult>>().mockResolvedValue({});
  const events = { booked: vi.fn(), changed: vi.fn() };
  const refresh = vi.fn().mockResolvedValue(4);
  const form = withSetup(() => useBookingForm<Values, object>({ kind: 'transfer', type, initial: INITIAL,
    request: (values) => ({ ...headRequest(values), text: values.text }), send, refresh, events }));
  await flushPromises();
  return { server, booking: form, send, events, refresh };
}

const refusal = (status: number, code: string, field?: string): ApiError =>
  new ApiError(status, code, 'No.', field === undefined ? [] : [{ field, code: 'REQUIRED', message: 'No.' }], undefined,
    { shortages: [{ field: 'lines[0].amount', available: { amount: 1, unit: TESTED }, requested: { amount: 2, unit: TESTED }, missing: { amount: 1, unit: TESTED } }] });
const TESTED = { id: 1, name: 'g', namePlural: 'g', abbreviation: 'g', decimals: 0, kind: 'WEIGHT' as const };

describe('the form of every booking (W19, W20)', () => {
  it('FM-BK-4: the default key is proposed and is no input; it stays for the next booking', async () => {
    const { booking: { form, head, submit }, send, events } = await booking();
    expect(head.hasKeys.value).toBe(true);
    expect(form.values.keyId).toBe('8');
    expect(form.dirty.value).toBe(false);
    form.set('keyId', '7');
    form.set('note', '  tidy up ');
    await submit();
    expect(send.mock.calls[0]?.[0]).toEqual({ keyId: 7, note: 'tidy up', text: '' });
    expect(events.booked).toHaveBeenCalledExactlyOnceWith({});
    expect(form.values).toEqual({ ...INITIAL, keyId: '8' });
    expect(form.dirty.value).toBe(false);
  });

  it('FM-BK-4: a booking type without key type asks for no key', async () => {
    const { booking: { head, submit }, send } = await booking('MERGE');
    expect(head.hasKeys.value).toBe(false);
    await submit();
    expect(send.mock.calls[0]?.[0]).toEqual({ text: '' });
  });

  it('W19: a proposal replaces no input; a new beginning does', async () => {
    const { booking: { form, propose, replace, clear } } = await booking();
    propose('text', 'proposed');
    expect(form.values.text).toBe('proposed');
    form.set('text', 'mine');
    propose('text', 'other');
    expect(form.values.text).toBe('mine');
    form.set('lines[0].amount', '5');
    propose('lines[0].dueDate', '2026-12-31'); // beside an amount that was entered already
    expect(form.values.lines).toEqual([{ amount: '5', dueDate: '2026-12-31' }]);
    replace({ text: 'new', lines: [{ amount: '', dueDate: '2027-01-31' }] });
    expect(form.values).toMatchObject({ text: 'new', lines: [{ amount: '', dueDate: '2027-01-31' }] });
    expect(form.dirty.value).toBe(false);
    clear();
    expect(form.values).toMatchObject({ text: '', keyId: '8' });
  });

  it('FM-BK-6: a lost answer is said as such, tells the pages, and nothing proposed since changes what is repeated', async () => {
    const { booking: { form, submit, propose, isRepeat, confirmDiscard }, send, events } = await booking();
    send.mockRejectedValueOnce(refusal(0, ErrorCode.NETWORK));
    await submit();
    expect(form.message.value).toEqual({ text: expect.stringContaining('Nobody knows whether this was booked') as string, conflict: false });
    expect(events.changed).toHaveBeenCalledTimes(1);
    expect(isRepeat()).toBe(true);
    propose('text', 'later');
    expect(form.values.text).toBe('');
    expect(await confirmDiscard()).toBe(true);
    expect(events.changed).toHaveBeenCalledTimes(2); // given up: what was booked meanwhile is read again
  });

  it.each([['confirmDiscard', (of: BookingForm<Values>) => of.confirmDiscard()], ['clear', (of: BookingForm<Values>) => of.clear()],
    ['replace', (of: BookingForm<Values>) => of.replace({ text: 'milk' })]] as const)(
    'FM-BK-6: %s ends what was sent without an answer: the same input is another booking', async (_name, giveUp) => {
      const { booking: made, send } = await booking();
      made.form.set('text', 'milk');
      send.mockRejectedValueOnce(refusal(0, ErrorCode.NETWORK));
      await made.submit();
      if (made.form.dirty.value && _name === 'confirmDiscard') {
        made.form.set('text', ''); // so that nothing is asked
      }
      await giveUp(made);
      made.form.set('text', 'milk');
      expect(made.isRepeat()).toBe(false);
      await made.submit();
      const keys = send.mock.calls.map(([, headers]) => (headers as Record<string, string>)['Idempotency-Key']);
      expect(new Set(keys).size).toBe(2);
    });

  it('FM-BK-6, D54: the warning about a lost answer: beside every notice and message of a later press, until it is settled', async () => {
    const { booking: made, send } = await booking();
    const objection = vi.fn<() => Promise<BookingNotice | undefined>>().mockResolvedValue(undefined);
    made.beforeSending(objection);
    made.form.set('text', 'milk');
    expect(made.unanswered.value).toBeUndefined();
    send.mockRejectedValueOnce(refusal(0, ErrorCode.NETWORK));
    await made.submit();
    expect(made.unanswered.value).toBeUndefined(); // the message of the form says it
    made.form.set('text', 'bread');
    expect([made.form.message.value, made.unanswered.value]).toEqual([undefined, 'another']); // it promises nothing about another input
    made.form.set('text', 'milk');
    expect(made.form.message.value?.text).toContain('it is not booked twice');
    expect(made.unanswered.value).toBeUndefined();
    made.form.set('text', 'bread');
    for (const reason of ['changed', 'unchecked'] as const) {
      objection.mockResolvedValueOnce({ reason, fields: [] });
      await made.submit();
      expect([made.notice.value?.reason, made.unanswered.value]).toEqual([reason, 'another']);
    }
    send.mockRejectedValueOnce(refusal(422, 'RULE'));
    await made.submit(); // refused: that was the other booking
    expect(made.unanswered.value).toBe('another');
    made.form.set('text', 'milk');
    expect(made.unanswered.value).toBe('repeat');
    send.mockRejectedValueOnce(refusal(409, ErrorCode.CONCURRENT_MODIFICATION));
    await made.submit(); // says nothing about the first one
    expect(made.unanswered.value).toBe('repeat');
    send.mockRejectedValueOnce(refusal(422, 'RULE'));
    await made.submit(); // the repetition is refused: it was not booked
    expect(made.unanswered.value).toBeUndefined();
  });

  it.each([['clear', (of: BookingForm<Values>) => of.clear()], ['submit', (of: BookingForm<Values>) => of.submit()]] as const)(
    'FM-BK-6, D54: the warning about a lost answer ends with %s', async (_name, end) => {
      const { booking: made, send } = await booking();
      made.form.set('text', 'milk');
      send.mockRejectedValueOnce(refusal(0, ErrorCode.NETWORK));
      await made.submit();
      made.form.set('text', 'bread');
      send.mockRejectedValueOnce(refusal(422, 'RULE'));
      await made.submit();
      expect(made.unanswered.value).toBe('another');
      await end(made);
      expect(made.unanswered.value).toBeUndefined();
    });

  it('FM-BK-6, D54, D72: what the page has read is no input: the version stays that of the request without answer, and a refusal is explained with it', async () => {
    setUpApp({ before: (fake) => fake.on('GET', '/api/v1/booking-types', () => jsonResponse({ content: TYPES })) });
    const initial = { ...EMPTY_HEAD, text: '', versions: { 1: '3' }, lines: [{ version: '3' }] };
    const bodies: string[] = [];
    const send = vi.fn<(body: string, headers: Record<string, string>) => Promise<BookingResult>>().mockRejectedValue(refusal(0, ErrorCode.NETWORK));
    const { form, submit, isRepeat, explainRefusal } = withSetup(() => useBookingForm<typeof initial, string>({ kind: 'transfer', type: 'MERGE', initial,
      request: ({ text, versions, lines }) => JSON.stringify({ text, versions, lines }), refresh: () => Promise.resolve(undefined),
      send: (body, headers) => {
        bodies.push(body);
        return send(body, headers);
      }, events: { booked: vi.fn(), changed: vi.fn() } }));
    const explain = vi.fn<(error: ApiError, sent: typeof initial) => Promise<undefined>>().mockResolvedValue(undefined);
    explainRefusal(explain);
    await flushPromises();
    form.set('text', 'a');
    await submit();
    form.set('text', 'b');
    form.propose('lines[0].version', '4');
    form.propose('versions', { 1: '4' });
    expect(isRepeat()).toBe(false);
    form.set('text', 'a');
    expect(isRepeat()).toBe(true);
    send.mockRejectedValueOnce(refusal(409, 'CONCURRENT_MODIFICATION'));
    await submit();
    expect(bodies).toEqual([bodies[0], bodies[0]]);
    expect(send.mock.calls[1]?.[1]).toEqual(send.mock.calls[0]?.[1]); // the same Idempotency-Key
    expect(explain.mock.calls[0]?.[1]).toMatchObject({ text: 'a', versions: { 1: '3' }, lines: [{ version: '3' }] });
    form.set('text', 'b');
    await submit();
    expect(bodies[2]).toBe('{"text":"b","versions":{"1":"4"},"lines":[{"version":"4"}]}');
  });

  it('D62: what was said of a press goes at the next one, also if that stops at a rule', async () => {
    const { booking: made, send } = await booking();
    made.beforeSending(() => Promise.resolve({ reason: 'unchecked', fields: [] }));
    await made.submit();
    expect(made.notice.value?.reason).toBe('unchecked');
    made.form.bind('note').onVnodeMounted({ component: {} } as never);
    made.form.set('note', 'x'.repeat(501));
    await made.submit();
    expect(made.form.errorsOf('note')).toHaveLength(1);
    expect(made.notice.value).toBeUndefined();
    expect(send).not.toHaveBeenCalled();
  });

  it('FM-BK-4, FM-BK-6: of the proposals held back while a booking is sent only the default key is for the next one', async () => {
    const { booking: made, send } = await booking();
    let answer: (result: BookingResult) => void = () => undefined;
    send.mockImplementationOnce(() => new Promise((resolve) => { answer = resolve; }));
    const sending = made.submit();
    await flushPromises();
    made.propose('text', 'of the booking before');
    made.propose('keyId', '7');
    expect(made.form.values).toMatchObject({ text: '', keyId: '8' });
    answer({});
    await sending;
    await flushPromises();
    expect(made.form.values).toMatchObject({ text: '', keyId: '7' });
  });

  it('FM-BK-6: giving up a lost booking drops its proposals and takes the default key read meanwhile', async () => {
    const { booking: made, send } = await booking();
    send.mockRejectedValueOnce(refusal(0, ErrorCode.NETWORK));
    await made.submit();
    made.propose('text', 'of the booking before');
    made.propose('keyId', '7');
    expect(made.form.values.keyId).toBe('8');
    expect(await made.confirmDiscard()).toBe(true);
    expect(made.form.values).toMatchObject({ text: '', keyId: '7' });
    await flushPromises();
    expect(made.form.values).toMatchObject({ text: '', keyId: '7' });
  });

  it('W19: a conflict is read again with the current version and keeps the input', async () => {
    const { booking: { form, submit }, send, events, refresh } = await booking();
    form.set('text', 'mine');
    send.mockRejectedValueOnce(refusal(409, ErrorCode.CONCURRENT_MODIFICATION));
    await submit();
    expect(form.message.value?.conflict).toBe(true);
    expect(events.changed).toHaveBeenCalledTimes(1);
    await form.reload();
    expect(refresh).toHaveBeenCalledTimes(1);
    expect(form.message.value).toBeUndefined();
    expect(form.values.text).toBe('mine');
    expect(form.version.value).toBe(4);
  });

  it('FM-BK-8: the shortages of a refusal are there until something is entered', async () => {
    const { booking: { form, submit, shortages }, send, events } = await booking();
    send.mockRejectedValueOnce(refusal(422, 'INSUFFICIENT_STOCK', 'lines[0].amount'));
    await submit();
    expect(shortages.value).toHaveLength(1);
    expect(events.changed).toHaveBeenCalledTimes(1);
    form.set('text', 'less');
    await flushPromises();
    expect(shortages.value).toEqual([]);
  });

  it('FM-BK-4: a refused key reads the keys again; a mere field error is no news about the stock', async () => {
    const { booking: { submit }, send, events, server } = await booking();
    send.mockRejectedValueOnce(refusal(400, 'VALIDATION_FAILED', 'keyId'));
    await submit();
    await flushPromises();
    expect(server.requestsTo('GET', '/api/v1/booking-types')).toHaveLength(2);
    expect(events.changed).not.toHaveBeenCalled();
  });

  it('D52: a time typed only in part, and a note that is too long, are not sent', async () => {
    const { booking: { form, submit }, send } = await booking();
    const fields = ['occurredAt', 'note'].map((path) => form.bind(path));
    fields.forEach(({ onVnodeMounted }, index) => onVnodeMounted({ component: { index } } as never));
    form.set('occurredAt', 'INCOMPLETE');
    form.set('note', 'x'.repeat(501));
    await submit();
    expect(send).not.toHaveBeenCalled();
    expect(form.errorsOf('occurredAt')[0]?.message).toContain('completely');
    expect(form.errorsOf('note')).toHaveLength(1);
  });

  it('W19: the keys that cannot be read are told, and the server is asked again on request', async () => {
    const { server } = setUpApp({ before: (fake) => fake.on('GET', '/api/v1/booking-types', () => problemResponse(403, 'FORBIDDEN', 'No.')) });
    const { head } = withSetup(() => useBookingForm<Values, object>({ kind: 'transfer', type: 'TRANSFER',
      initial: INITIAL, request: () => ({}), send: () => Promise.resolve({}),
      refresh: () => Promise.resolve(undefined), events: { booked: vi.fn(), changed: vi.fn() } }));
    await flushPromises();
    expect(head.types.failed.value).toBe(true);
    server.on('GET', '/api/v1/booking-types', () => jsonResponse({ content: TYPES }));
    await head.types.load();
    expect(head.keys.value.map(({ label }) => label)).toEqual(['Tidy', 'Usual']);
  });

  it('W19.4, W19.5: a refusal is handed on, and a request without lines takes an amount, too', async () => {
    setUpApp({ before: (fake) => fake.on('GET', '/api/v1/booking-types', () => jsonResponse({ content: [] })) });
    const refused = vi.fn();
    const error = refusal(422, 'STOCK_AMOUNT_EXCEEDED', 'amount');
    const made = withSetup(() => useBookingForm<BookingHeadValues & { amount: string; unit: string }, object>({ kind: 'opening', type: 'OPEN',
      initial: { ...EMPTY_HEAD, amount: '', unit: '' }, request: () => ({}), send: () => Promise.reject(error), refresh: vi.fn(), refused,
      fieldOf: (field) => field, events: { booked: vi.fn(), changed: vi.fn() } }));
    await made.submit();
    expect(refused).toHaveBeenCalledExactlyOnceWith(error);
    await made.takeAmount('', { amount: 1.5, unit: TESTED });
    expect(made.form.values).toMatchObject({ amount: '1.5', unit: '1' });
  });
});
