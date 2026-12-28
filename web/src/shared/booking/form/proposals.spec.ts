import { flushPromises } from '@vue/test-utils';
import { describe, expect, it, vi } from 'vitest';
import { nextTick, ref } from 'vue';
import { ApiError, ErrorCode } from '@/api';
import { setUpApp, withSetup } from '@/test/app';
import { jsonResponse } from '@/test/fakeServer';
import type { BookingResult } from '../requests';
import { useBookingForm } from './bookingForm';
import { EMPTY_HEAD, type BookingHeadValues } from './bookingHead';
import { FREEZER_RULE, useFreezerConfirmations } from './freezer';
import { useBookingPreview } from './preview';
import { isEntered, useProposals } from './proposals';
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

function bookingOf(send: () => Promise<BookingResult> = () => Promise.resolve({})) {
  setUpApp({ before: (fake) => fake.on('GET', '/api/v1/booking-types', () => jsonResponse({ content: [] })) });
  return withSetup(() => useBookingForm<Values, object>({ kind: 'transfer', type: 'TRANSFER', initial: { ...EMPTY_HEAD, lines: [LINE] },
    request: ({ lines }) => ({ lines }), send, refresh: () => Promise.resolve(undefined), events: { booked: vi.fn(), changed: vi.fn() } }));
}

/** A form whose due date the "server" proposes for the location. */
async function proposing(send?: () => Promise<BookingResult>) {
  const booking = bookingOf(send);
  const { form } = booking;
  const day = ref<string | undefined>('2026-12-31');
  const preview = withSetup(() => useBookingPreview({ subject: () => 'jam', input: () => JSON.stringify([form.values.lines[0]?.locationId, day.value]),
    read: () => Promise.resolve({ due: day.value }) }));
  const proposals = withSetup(() => useProposals(booking, preview, ({ due }) => [{ path: DUE, value: due ?? '' }]));
  await flushPromises();
  const answer = async (next: string | undefined) => {
    day.value = next;
    await nextTick();
    await preview.load();
    await nextTick();
  };
  return { booking, form, proposals, answer, due: () => form.values.lines[0]?.dueDate };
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
    expect([due(), isEntered(form, DUE), proposals.isProposed(DUE)]).toEqual(['', false, false]);
    expect(proposals.settle({ due: '2027-01-31' })(DUE)).toBe('');
  });

  it('W19.5: a proposal that no longer exists goes; what is booked is that of the given answer', async () => {
    const { form, proposals, answer, due } = await proposing();
    expect(proposals.settle({ due: '2027-05-05' })(DUE)).toBe('2027-05-05');
    expect(proposals.settle({ due: '2027-05-05' })('lines[0].locationId')).toBe(''); // nothing is proposed for it
    await answer(undefined);
    expect(due()).toBe('');
    form.set(DUE, '2027-02-02');
    expect(proposals.settle({ due: '2027-05-05' })(DUE)).toBe('2027-02-02');
  });

  it('D62: a proposal can be taken back, input cannot', async () => {
    const { form, proposals, due } = await proposing();
    proposals.withdraw(DUE);
    expect([due(), form.dirty.value]).toEqual(['', false]);
    form.set(DUE, '2027-02-02');
    proposals.withdraw(DUE);
    expect(due()).toBe('2027-02-02');
  });

  it('FM-BK-6: after a lost answer no proposal changes what a repetition sends', async () => {
    const { booking, answer, due } = await proposing(() => Promise.reject(new ApiError(0, ErrorCode.NETWORK, '', [])));
    await booking.submit().catch(() => undefined);
    await answer('2027-01-31');
    expect(due()).toBe('2026-12-31');
    expect(booking.isRepeat()).toBe(true);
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
