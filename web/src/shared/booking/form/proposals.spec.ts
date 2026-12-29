import { flushPromises } from '@vue/test-utils';
import { describe, expect, it, vi } from 'vitest';
import { nextTick, ref } from 'vue';
import { ApiError, ErrorCode } from '@/api';
import { setUpApp, withSetup } from '@/test/app';
import type { FormRules } from '@/shared/form';
import { textKey } from '@/shared/i18n';
import { jsonResponse } from '@/test/fakeServer';
import type { BookingResult } from '../requests';
import { useBookingForm } from './bookingForm';
import { EMPTY_HEAD, type BookingHeadValues } from './bookingHead';
import { FREEZER_RULE, useFreezerConfirmations } from './freezer';
import { useBookingPreview, type PreviewAnswer } from './preview';
import { isEmptied, isEntered, useProposals } from './proposals';
import { useRecordField } from './recordField';

interface Line {
  locationId: string;
  dueDate: string;
  confirmNotFreezable: boolean;
}
type Values = BookingHeadValues & { lines: Line[] };
const LINE: Line = { locationId: '', dueDate: '', confirmNotFreezable: false };
const DUE = 'lines[0].dueDate';
const CONFIRMATION = 'lines[0].confirmNotFreezable';

function bookingOf(send: (body: object, headers: object) => Promise<BookingResult> = () => Promise.resolve({}), rules: FormRules = {}) {
  setUpApp({ before: (fake) => fake.on('GET', '/api/v1/booking-types', () => jsonResponse({ content: [] })) });
  return withSetup(() => useBookingForm<Values, object>({ kind: 'transfer', type: 'TRANSFER', initial: { ...EMPTY_HEAD, lines: [LINE] }, rules,
    labels: { 'lines[].dueDate': textKey('web.booking.date.due'), 'lines[].confirmNotFreezable': textKey('web.booking.freezer.confirm') },
    request: ({ lines }) => ({ lines }), send, refresh: () => Promise.resolve(undefined), events: { booked: vi.fn(), changed: vi.fn() } }));
}

const NETWORK = new ApiError(0, ErrorCode.NETWORK, '', []);
type Send = (body: object, headers: object) => Promise<BookingResult>;

/** A form whose due date the "server" proposes for the location: `day` is what it says now. */
async function proposing(send?: Send, demanded?: () => readonly string[], rules?: FormRules,
  mustBeSeen?: (answer: { due: string | undefined }) => boolean) {
  const booking = bookingOf(send, rules);
  const { form } = booking;
  const day = ref<string | undefined>('2026-12-31');
  const read = vi.fn(() => Promise.resolve({ due: day.value }));
  const preview = withSetup(() => useBookingPreview({ subject: () => 'jam', input: () => JSON.stringify([form.values.lines[0]?.locationId]), read }));
  const proposals = withSetup(() => useProposals(booking, preview, { proposed: ({ due }) => [{ path: DUE, value: due ?? '' }], fields: () => [DUE],
    ...(demanded === undefined ? {} : { demanded }), ...(mustBeSeen === undefined ? {} : { mustBeSeen }) }));
  await flushPromises();
  const answer = async (next: string | undefined) => {
    day.value = next;
    await preview.load();
    await nextTick();
  };
  return { booking, form, day, read, preview, proposals, answer, due: () => form.values.lines[0]?.dueDate };
}

describe('proposals of a preview (W19.4, W19.5)', () => {
  it('W19.5: a field follows the proposal until the user enters something; that is no input', async () => {
    const { form, proposals, answer, due } = await proposing();
    expect([due(), proposals.isProposed(DUE), isEntered(form, DUE), form.dirty.value]).toEqual(['2026-12-31', true, false, false]);
    await answer('2027-01-31');
    expect(due()).toBe('2027-01-31');
    form.set(DUE, '2027-02-02');
    await answer('2027-03-31');
    expect([due(), proposals.isProposed(DUE), isEntered(form, DUE)]).toEqual(['2027-02-02', false, true]);
  });

  it('W19.5: an emptied field stays empty, also when the server proposes nothing meanwhile', async () => {
    const { form, proposals, answer, due } = await proposing();
    form.set(DUE, '');
    await answer(undefined);
    await answer('2027-01-31');
    expect([due(), isEntered(form, DUE), isEmptied(form, DUE), proposals.isProposed(DUE)]).toEqual(['', false, true, false]);
  });

  it('W19.5: a proposal that no longer exists goes', async () => {
    const { answer, due } = await proposing();
    await answer(undefined);
    expect(due()).toBe('');
  });

  it('D62: a proposal can be taken back, input cannot', async () => {
    const { form, proposals, due } = await proposing();
    proposals.withdraw(DUE);
    expect([due(), form.dirty.value]).toEqual(['', false]);
    form.set(DUE, '2027-02-02');
    proposals.withdraw(DUE);
    expect(due()).toBe('2027-02-02');
  });
});

describe('from the press to the answer (FM-BK-6, D62)', () => {
  /** A request that waits; its answer comes when the test says so. */
  function heldSend() {
    const waiting: { answer: (result: BookingResult) => void; fail: (error: unknown) => void }[] = [];
    const send = vi.fn<Send>(() => new Promise((answer, fail) => { waiting.push({ answer, fail }); }));
    const arrived = (count: number) => vi.waitUntil(() => waiting.length === count);
    return { send, waiting, arrived };
  }
  const keyOf = (send: ReturnType<typeof heldSend>['send'], call: number) => (send.mock.calls[call]?.[1] as Record<string, string>)['Idempotency-Key'];

  it('FM-BK-6: a proposal that arrives between the press and the lost answer waits: the repetition has the same key and body', async () => {
    const { send, waiting, arrived } = heldSend();
    const { booking, form, answer, due } = await proposing(send);
    const first = booking.submit();
    await arrived(1);
    await answer('2027-01-31');
    booking.propose('note', 'later');
    expect([due(), form.values.note]).toEqual(['2026-12-31', '']);
    waiting[0]?.fail(NETWORK);
    await first;
    await answer('2027-02-28');
    expect([due(), booking.isRepeat(), booking.isOpen()]).toEqual(['2026-12-31', true, false]);
    const second = booking.submit();
    await arrived(2);
    waiting[1]?.answer({});
    await second;
    expect(keyOf(send, 1)).toBe(keyOf(send, 0));
    expect(send.mock.calls[1]?.[0]).toEqual(send.mock.calls[0]?.[0]);
    expect(form.values.note).toBe(''); // it was for the booking that is done
  });

  it('FM-BK-6: what waited is put in once the user changes the input after a lost answer, or the booking was refused', async () => {
    for (const error of [NETWORK, new ApiError(422, 'RULE', 'No.', [])]) {
      const { send, waiting, arrived } = heldSend();
      const { booking, form, answer, due } = await proposing(send);
      const pressed = booking.submit();
      await arrived(1);
      await answer('2027-01-31');
      booking.propose('note', 'later');
      waiting[0]?.fail(error);
      await pressed;
      if (error === NETWORK) {
        form.set('occurredAt', '2026-12-24T10:00');
      }
      await nextTick();
      expect([due(), form.values.note]).toEqual(['2027-01-31', 'later']);
    }
  });

  it('FM-BK-6: what has changed since the press is not in the request', async () => {
    const send = vi.fn<Send>().mockResolvedValue({});
    const { booking, form, preview } = await proposing(send);
    let answered: (value: PreviewAnswer<{ due: string | undefined }>) => void = () => undefined;
    vi.spyOn(preview, 'answer').mockReturnValue(new Promise((resolve) => { answered = resolve; }));
    const pressed = booking.submit();
    await nextTick();
    form.set('lines[0].locationId', '9');
    answered({ state: 'answered', value: { due: '2026-12-31' } });
    await pressed;
    expect(send.mock.calls[0]?.[0]).toEqual({ lines: [{ ...LINE, dueDate: '2026-12-31' }] });
  });

  it('D62: pressed before the server has answered to the input: a change of what is shown books nothing and is named; the next press books', async () => {
    const send = vi.fn<Send>().mockResolvedValue({});
    const { booking, form, day, due } = await proposing(send);
    form.set('lines[0].locationId', '2');
    day.value = '2027-03-03';
    await booking.submit();
    expect(send).not.toHaveBeenCalled();
    expect(due()).toBe('2027-03-03');
    expect(booking.notice.value).toEqual({ reason: 'changed', fields: [DUE] });
    expect(booking.notice.value && booking.namesOf(booking.notice.value)).toEqual([{ key: 'web.booking.date.due' }]);
    await booking.submit();
    expect(send.mock.calls.map(([body]) => body)).toEqual([{ lines: [{ ...LINE, locationId: '2', dueDate: '2027-03-03' }] }]);
    expect(booking.notice.value).toBeUndefined();
  });

  it('W19.5: pressed before the server has answered: it is asked once, and what stays as it is shown is booked', async () => {
    const send = vi.fn<Send>().mockResolvedValue({});
    const { booking, form, read } = await proposing(send);
    form.set('lines[0].locationId', '2');
    await booking.submit();
    expect(read).toHaveBeenCalledTimes(2);
    expect(send).toHaveBeenCalledTimes(1);
  });

  it('FM-BK-12: something that must be confirmed by now stops the booking as well', async () => {
    const send = vi.fn<Send>().mockResolvedValue({});
    const { booking } = await proposing(send, () => [CONFIRMATION]);
    await booking.submit();
    expect(send).not.toHaveBeenCalled();
    expect(booking.notice.value?.fields).toEqual([CONFIRMATION]);
    booking.dismissNotice();
    expect(booking.notice.value).toBeUndefined();
  });

  it('W19.5: the server cannot be asked: said once, the next press with the same input books what is shown', async () => {
    const send = vi.fn<Send>().mockResolvedValue({});
    const { booking, form, read } = await proposing(send);
    read.mockRejectedValue(new ApiError(500, 'INTERNAL_ERROR', '', []));
    form.set('lines[0].locationId', '2');
    await booking.submit();
    expect(booking.notice.value?.reason).toBe('unchecked');
    form.set('lines[0].locationId', '3');
    await booking.submit(); // another input is another question
    expect([send.mock.calls.length, booking.notice.value?.reason]).toEqual([0, 'unchecked']);
    await booking.submit();
    expect(send.mock.calls[0]?.[0]).toEqual({ lines: [{ ...LINE, locationId: '3', dueDate: '2026-12-31' }] });
  });

  it.each([
    ['another proposal', '2027-03-03', false, { reason: 'changed', fields: [DUE] }],
    ['something beyond the input', '2026-12-31', true, { reason: 'effect', fields: [] }],
    ['nothing the page does not show', '2026-12-31', false, undefined],
  ] as const)('D66: a preview that failed has shown nothing; asked again at the press the server says %s', async (_what, due, more, notice) => {
    const send = vi.fn<Send>().mockResolvedValue({});
    const { booking, form, day, read, preview } = await proposing(send, undefined, undefined, () => more);
    read.mockRejectedValueOnce(NETWORK);
    form.set('lines[0].locationId', '2');
    await preview.load();
    expect([preview.failed.value, preview.pending.value]).toEqual([true, false]);
    day.value = due;
    await booking.submit();
    expect(booking.notice.value).toEqual(notice);
    expect(send).toHaveBeenCalledTimes(notice === undefined ? 1 : 0);
    await booking.submit();
    expect(send.mock.calls[0]?.[0]).toEqual({ lines: [{ ...LINE, locationId: '2', dueDate: due }] });
  });

  it('W19.5: where everything was entered or emptied, a preview that fails blocks nothing', async () => {
    const send = vi.fn<Send>().mockResolvedValue({});
    const { booking, form, read } = await proposing(send);
    read.mockRejectedValue(NETWORK);
    form.set('lines[0].locationId', '2');
    form.set(DUE, '');
    await booking.submit();
    expect(send.mock.calls[0]?.[0]).toEqual({ lines: [{ ...LINE, locationId: '2' }] });
  });

  it('W19.5: what the server refuses of an input just entered is said at its field, and nothing is sent', async () => {
    const send = vi.fn<Send>();
    const { booking, form, read } = await proposing(send);
    read.mockRejectedValue(new ApiError(400, ErrorCode.VALIDATION_FAILED, 'No.', [{ field: 'lines[0].locationId', code: 'UNKNOWN_ID', message: 'Gone.' }]));
    form.set('lines[0].locationId', '2');
    await booking.submit();
    expect(send).not.toHaveBeenCalled();
    expect(form.errorsOf('lines[0].locationId')).toEqual([{ code: 'UNKNOWN_ID', message: 'Gone.' }]);
  });

  it('FM-BK-6: a rule that is new since the press does not stop the repetition', async () => {
    let isRequired = false;
    const send = vi.fn<Send>().mockRejectedValueOnce(NETWORK).mockResolvedValue({});
    const { booking, form } = await proposing(send, undefined, { note: [() => (isRequired ? { code: 'REQUIRED', key: textKey('web.form.required') } : undefined)] });
    form.bind('note').onVnodeMounted({ component: {} } as never);
    await booking.submit();
    isRequired = true;
    await booking.submit();
    expect(keyOf(send, 1)).toBe(keyOf(send, 0));
  });

  it('W19.5: what began before a booking was sent knows it; with several lines a field is called with its line', async () => {
    const { booking, form } = await proposing(() => Promise.reject(NETWORK));
    const before = booking.mark();
    expect(before()).toBe(true);
    const pressed = booking.submit();
    const during = booking.mark();
    await pressed;
    expect([before(), during(), booking.mark()()]).toEqual([false, false, true]);
    form.rows<Line>('lines').add(LINE);
    expect(booking.namesOf({ reason: 'changed', fields: ['lines[1].dueDate', 'lines[1].unknown'] }))
      .toEqual([{ key: 'web.booking.form.fieldOfLine', args: [{ number: 2 }, { key: 'web.booking.date.due' }] }]);
  });
});

describe('the confirmation of the freezer (FM-BK-12, D57)', () => {
  it('FM-BK-12: must be given while it is asked for', () => {
    expect(FREEZER_RULE(true, { values: undefined })).toBeUndefined();
    expect(FREEZER_RULE(false, { values: undefined })?.code).toBe('REQUIRED');
  });

  it('FM-BK-12: belongs to its line; another location takes it back', async () => {
    const { form } = bookingOf();
    const rows = form.rows<Line>('lines');
    const freezer = ref('2');
    const { isAsked } = withSetup(() => useFreezerConfirmations(form, () => rows.items.map(({ locationId }, index) =>
      ({ key: rows.key(index), path: `lines[${index}].confirmNotFreezable`, locationId, notFreezable: locationId === freezer.value }))));
    const first = rows.key(0);
    expect(isAsked(first)).toBe(false);
    form.set('lines[0].locationId', '2');
    await nextTick();
    expect(isAsked(first)).toBe(true);
    form.set(CONFIRMATION, true);
    rows.add({ ...LINE, locationId: '2' });
    rows.move(1, 0);
    await nextTick();
    expect(rows.items.map(({ confirmNotFreezable }) => confirmNotFreezable)).toEqual([false, true]);
    form.set('lines[1].locationId', '3');
    await nextTick();
    expect([rows.items[1]?.confirmNotFreezable, isAsked(first), isAsked(rows.key(0)), isAsked(99)]).toEqual([false, false, true, false]);
  });

  it('D57: refused without a preview that asked: it is asked for until the location changes, also after the message has gone', async () => {
    const booking = bookingOf(() => Promise.reject(new ApiError(400, ErrorCode.VALIDATION_FAILED, 'No.', [
      { field: CONFIRMATION, code: 'NOT_FREEZABLE', message: 'Please confirm.' }])));
    const { form } = booking;
    const { isAsked } = withSetup(() => useFreezerConfirmations(form, () =>
      [{ key: 'part', path: CONFIRMATION, locationId: form.values.lines[0]?.locationId ?? '', notFreezable: false }]));
    await booking.submit();
    await nextTick();
    expect(isAsked('part')).toBe(true);
    form.set(CONFIRMATION, true);
    form.set(CONFIRMATION, false);
    await nextTick();
    expect([form.errorsOf(CONFIRMATION), isAsked('part')]).toEqual([[], true]);
    form.set('lines[0].locationId', '3');
    await nextTick();
    expect(isAsked('part')).toBe(false);
  });
});

describe('a record named by a booking (FM-L-1, D63)', () => {
  it('FM-L-1: offers the active ones and its own; an inactive one is refused, but not when a request is repeated', async () => {
    setUpApp();
    const load = vi.fn().mockResolvedValue([{ id: 1, name: 'Fridge', active: true }, { id: 4, name: 'Shelf', active: false }]);
    const isRepeat = ref(false);
    const chosen = ref(['4', '']);
    const field = withSetup(() => useRecordField({ load, field: 'locationId', named: () => [{ id: 9, name: 'Cellar' }], chosen: () => chosen.value,
      isRepeat: () => isRepeat.value }));
    await flushPromises();
    expect(field.options('').map(({ value }) => value)).not.toContain('4');
    expect(field.options('4').map(({ value }) => value)).toContain('4');
    expect(field.available('4', { values: undefined })?.code).toBe('REFERENCE_UNAVAILABLE');
    expect(field.available('1', { values: undefined })).toBeUndefined();
    isRepeat.value = true;
    expect(field.available('4', { values: undefined })).toBeUndefined();
  });

  it('FM-L-1: is read again only when the server refused this field, in whatever line', async () => {
    setUpApp();
    const load = vi.fn().mockResolvedValue([]);
    const field = withSetup(() => useRecordField({ load, field: 'locationId', chosen: () => [], isRepeat: () => false }));
    await flushPromises();
    const refusal = (path: string) => new ApiError(400, ErrorCode.VALIDATION_FAILED, 'No.', [{ field: path, code: 'UNKNOWN_ID', message: 'No.' }]);
    field.refused(refusal('lines[0].storeId'));
    await flushPromises();
    expect(load).toHaveBeenCalledTimes(1);
    field.refused(refusal('lines[1].locationId'));
    await flushPromises();
    field.refused(refusal('locationId'));
    await flushPromises();
    expect(load).toHaveBeenCalledTimes(3);
  });
});
