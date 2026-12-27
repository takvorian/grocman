import { render } from '@testing-library/vue';
import { describe, expect, it, onTestFinished, vi } from 'vitest';
import { defineComponent } from 'vue';
import { registerBookingDialogs, openedBooking, stockChanged, useStockBooking, useStockRevision, type StockBooking } from '.';

/** A page that shows stock, with a reading the test ends. */
function page(reload: () => Promise<unknown>) {
  let booking: StockBooking | undefined;
  const view = render(defineComponent({ setup() {
    booking = useStockBooking(reload);
    return () => null;
  } }));
  return { booking: booking as unknown as StockBooking, view };
}

describe('the revision of the stock (W00.8, W03.3)', () => {
  it('W00.8: it rises with every change, whoever says so', () => {
    const revision = useStockRevision();
    const before = revision.value;
    stockChanged();
    stockChanged();
    expect(revision.value).toBe(before + 2);
  });

  it('W00.8: every page that shows stock reads once per change, until it is left', () => {
    const [first, second] = [vi.fn(() => Promise.resolve()), vi.fn(() => Promise.resolve())];
    const { view } = page(first);
    page(second);
    stockChanged();
    expect([first, second].map((reload) => reload.mock.calls.length)).toEqual([1, 1]);
    view.unmount();
    stockChanged();
    expect([first, second].map((reload) => reload.mock.calls.length)).toEqual([1, 2]);
  });

  it('W03.3: a booking is answered once the page shows what it left', async () => {
    onTestFinished(registerBookingDialogs({ purchase: () => Promise.resolve({ default: {} }) }));
    let read: () => void = () => undefined;
    const reload = vi.fn(() => new Promise<void>((resolve) => { read = resolve; }));
    const { booking } = page(reload);
    const answered = vi.fn();
    const booked = booking.book({ kind: 'purchase' }).then(answered);
    stockChanged(); // as the shell does, before the answer
    openedBooking().value?.answer({});
    await new Promise((resolve) => { setTimeout(resolve); });
    expect(answered).not.toHaveBeenCalled();
    read();
    await booked;
    expect(answered).toHaveBeenCalledWith({});
    expect(reload).toHaveBeenCalledOnce();
  });
});
