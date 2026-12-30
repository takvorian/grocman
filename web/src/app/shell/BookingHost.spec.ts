import { screen, within } from '@testing-library/vue';
import { onTestFinished, describe, expect, it } from 'vitest';
import { defineComponent, h, nextTick, onMounted } from 'vue';
import { openBooking, openedBooking, overrideBookingDialogs, type BookingDialogLoader } from '@/shared/booking';
import { arrivalAt, onPage, pageBecomes, removed } from '@/test/events';
import { withBookings } from '@/test/booking/testBookings';
import { BOOKER, READER, renderStock } from '@/test/stock/stockPages';

const dialog = (name: string) => onPage(() => screen.queryByRole('dialog', { name }));

describe('BookingHost (W03.3)', () => {
  it('W03.3: the dialog opens above the page with what the page handed over, and answers what was booked', async () => {
    withBookings(['purchase']);
    const { user } = await renderStock({ permissions: BOOKER });
    const answer = openBooking({ kind: 'purchase' });
    const shown = await dialog('purchase');
    expect(within(shown).getByRole('status')).toHaveTextContent('{"kind":"purchase"}');
    expect(screen.getByRole('table', { name: 'Stock' })).toBeInTheDocument();
    await user.click(within(shown).getByRole('button', { name: 'Book stock' }));
    await expect(answer).resolves.toEqual({});
    await removed(shown);
  });

  it('W03.3: closing the dialog answers that nothing was booked; each opening is a new dialog', async () => {
    withBookings(['purchase', 'split']);
    const { user } = await renderStock({ permissions: BOOKER });
    const answer = openBooking({ kind: 'purchase' });
    await dialog('purchase');
    await user.keyboard('{Escape}');
    await expect(answer).resolves.toBeUndefined();
    void openBooking({ kind: 'split' });
    expect(within(await dialog('split')).getByRole('status')).toHaveTextContent('{"kind":"split"}');
  });

  it('W03.3: when the page below changes, the caller learns that nothing was booked', async () => {
    withBookings(['purchase']);
    const { router } = await renderStock({ permissions: BOOKER });
    const answer = openBooking({ kind: 'purchase' });
    const shown = await dialog('purchase');
    const arrived = arrivalAt(router, '/products');
    await router.push('/products');
    await arrived;
    await expect(answer).resolves.toBeUndefined();
    await removed(shown);
  });

  it('W03.3: nothing opens without the permission of the booking', async () => {
    withBookings(['purchase']);
    await renderStock({ permissions: READER });
    await expect(openBooking({ kind: 'purchase' })).resolves.toBeUndefined();
    expect(screen.queryByRole('dialog')).toBeNull();
  });

  it('W03.3: a dialog that cannot be loaded is said once, and the caller goes on', async () => {
    const { reportRejectionsToWindow } = await import('@/test/rejections');
    reportRejectionsToWindow();
    onTestFinished(overrideBookingDialogs({ purchase: () => Promise.reject(new Error('chunk')) }));
    const { notices } = await renderStock({ permissions: BOOKER });
    await expect(openBooking({ kind: 'purchase' })).resolves.toBeUndefined();
    await pageBecomes(() => expect(notices.notices).toHaveLength(1));
  });

  describe('a dialog that loads slowly', () => {
    /** The purchase, whose loading the test ends, was asked for on the stock page and given up by going to the products. */
    async function givenUpWhileLoading() {
      let end: { resolve: (loaded: Awaited<ReturnType<BookingDialogLoader>>) => void; reject: (error: Error) => void }
        | undefined;
      onTestFinished(overrideBookingDialogs({ split: () => import('@/test/booking/TestBookingDialog.vue'),
        purchase: () => new Promise((resolve, reject) => { end = { resolve, reject }; }) }));
      const app = await renderStock({ permissions: BOOKER });
      const purchase = openBooking({ kind: 'purchase' });
      await nextTick(); // the shell begins to load it
      const arrived = arrivalAt(app.router, '/products');
      await app.router.push('/products');
      await arrived;
      await expect(purchase).resolves.toBeUndefined();
      return { ...app, end: end as NonNullable<typeof end> };
    }

    it('W03.3: its failure leaves the dialog opened since then alone, which still answers', async () => {
      const { reportRejectionsToWindow } = await import('@/test/rejections');
      reportRejectionsToWindow();
      const { user, notices, end } = await givenUpWhileLoading();
      const split = openBooking({ kind: 'split' });
      const shown = await dialog('split');
      end.reject(new Error('chunk'));
      await pageBecomes(() => expect(notices.notices).toHaveLength(1));
      expect(shown).toBeInTheDocument();
      await user.click(within(shown).getByRole('button', { name: 'Book stock' }));
      await expect(split).resolves.toEqual({});
    });

    it('W03.3: once given up it is not shown when it has loaded, neither alone nor in place of another', async () => {
      const { end } = await givenUpWhileLoading();
      void openBooking({ kind: 'split' });
      const shown = await dialog('split');
      end.resolve({ default: defineComponent(() => () => h('p', 'late')) });
      await new Promise((resolve) => { setTimeout(resolve); });
      expect(screen.queryByText('late')).toBeNull();
      expect(shown).toBeInTheDocument();
    });
  });

  it('W03.3: each opening is a dialog of its own, also right after one of the same kind', async () => {
    let mounted = 0;
    const own = defineComponent({ emits: ['close'], setup(_, { emit }) {
      onMounted(() => { mounted += 1; });
      return () => h('button', { onClick: () => emit('close') }, 'Give up');
    } });
    onTestFinished(overrideBookingDialogs({ purchase: () => Promise.resolve({ default: own }) }));
    const { user } = await renderStock({ permissions: BOOKER });
    const again = openBooking({ kind: 'purchase' }).then(() => void openBooking({ kind: 'purchase' }));
    await user.click(await onPage(() => screen.queryByRole('button', { name: 'Give up' })));
    await again;
    await pageBecomes(() => expect(mounted).toBe(2));
    openedBooking().value?.answer(undefined);
    void openBooking({ kind: 'purchase' }); // before the shell has drawn that the last one ended
    await pageBecomes(() => expect(mounted).toBe(3));
    expect(screen.getAllByRole('button', { name: 'Give up' })).toHaveLength(1);
  });
});
