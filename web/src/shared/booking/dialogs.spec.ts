import { afterEach, describe, expect, it } from 'vitest';
import { defineComponent, type PropType } from 'vue';
import { shippedTexts } from '@/test/shippedTexts';
import { ICONS } from '@/shared/ui/icons';
import {
  BOOKING_KINDS, defineBookingDialogs, isBookingAvailable, openBooking, openedBooking, registerBookingDialogs, type BookingKind,
  type BookingRequest,
} from '.';

const dialogOf = <K extends BookingKind>() => () => Promise.resolve({ default: defineComponent({
  props: { request: { type: Object as PropType<BookingRequest<K>>, required: true } } }) });
const load = dialogOf<BookingKind>();
const opened = openedBooking();
let remove: (() => void) | undefined;

afterEach(() => {
  opened.value?.answer(undefined);
  remove?.();
  remove = undefined;
});

describe('the seam of the booking dialogs (W03.3)', () => {
  it('W03.3: a kind is available while a dialog is registered for it', () => {
    expect(isBookingAvailable('transfer')).toBe(false);
    remove = registerBookingDialogs(defineBookingDialogs({ transfer: load }));
    expect(isBookingAvailable('transfer')).toBe(true);
    expect(isBookingAvailable('split')).toBe(false);
    remove();
    expect(isBookingAvailable('transfer')).toBe(false);
  });

  it('W03.3: a kind has one dialog, a second one is refused as a whole', () => {
    remove = registerBookingDialogs({ transfer: load });
    expect(() => registerBookingDialogs({ split: load, transfer: load })).toThrow('transfer');
    expect(isBookingAvailable('split')).toBe(false);
  });

  it('W03.3: the caller gets what was booked, or nothing when the user gave up', async () => {
    remove = registerBookingDialogs({ purchase: load });
    const booked = openBooking({ kind: 'purchase' });
    expect(opened.value?.request).toEqual({ kind: 'purchase' });
    opened.value?.answer({});
    await expect(booked).resolves.toEqual({});
    const givenUp = openBooking({ kind: 'purchase' });
    opened.value?.answer(undefined);
    await expect(givenUp).resolves.toBeUndefined();
    expect(opened.value).toBeUndefined();
  });

  it('W03.3: without a dialog, or while one is open, nothing opens and nothing is booked', async () => {
    await expect(openBooking({ kind: 'purchase' })).resolves.toBeUndefined();
    remove = registerBookingDialogs({ purchase: load });
    void openBooking({ kind: 'purchase' });
    const first = opened.value;
    await expect(openBooking({ kind: 'purchase' })).resolves.toBeUndefined();
    expect(opened.value).toBe(first);
  });

  it('W03.3: a request that has ended answers nothing any more; the one opened since then stays and gets its own answer', async () => {
    remove = registerBookingDialogs({ purchase: load, split: load });
    const first = openBooking({ kind: 'purchase' });
    const ended = opened.value;
    ended?.answer(undefined);
    await expect(first).resolves.toBeUndefined();
    const second = openBooking({ kind: 'split' });
    ended?.answer(undefined);
    ended?.answer({});
    expect(opened.value?.request.kind).toBe('split');
    opened.value?.answer({});
    await expect(second).resolves.toEqual({});
  });

  it('W03.3: the types refuse a dialog under a kind whose request it does not take (checked by vue-tsc)', () => {
    const transfer = dialogOf<'transfer'>();
    const withdrawal = dialogOf<'consumption' | 'spoilage'>();
    expect(defineBookingDialogs({ transfer, consumption: withdrawal, spoilage: withdrawal, split: load })).toHaveProperty('split');
    // @ts-expect-error a transfer dialog does not take what merging hands over
    defineBookingDialogs({ merge: transfer });
    // @ts-expect-error there is no such booking
    defineBookingDialogs({ transfers: transfer });
    // @ts-expect-error a dialog without the prop `request`
    defineBookingDialogs({ transfer: () => Promise.resolve({ default: defineComponent({}) }) });
  });

  it('W00.9: every kind has a pictogram of its own and a text in both languages', () => {
    const kinds = Object.values(BOOKING_KINDS);
    expect(kinds.map(({ icon }) => icon).filter((icon) => ICONS[icon] === undefined)).toEqual([]);
    expect(new Set(kinds.map(({ icon }) => ICONS[icon])).size).toBe(kinds.length);
    for (const language of ['en', 'de'] as const) {
      expect(kinds.map(({ label }) => shippedTexts(language).get(label)).filter((text) => text === undefined)).toEqual([]);
    }
  });

  it('W03.3: a booking needs STOCK_BOOK, the shopping list SHOPPING_WRITE', () => {
    const other = (Object.keys(BOOKING_KINDS) as BookingKind[]).filter((kind) => BOOKING_KINDS[kind].permission !== 'STOCK_BOOK');
    expect(other).toEqual(['shoppingList']);
    expect(BOOKING_KINDS.shoppingList.permission).toBe('SHOPPING_WRITE');
  });
});
