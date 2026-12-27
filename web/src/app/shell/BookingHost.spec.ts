import { screen, within } from '@testing-library/vue';
import { onTestFinished, describe, expect, it } from 'vitest';
import { openBooking, registerBookingDialogs } from '@/shared/booking';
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
    onTestFinished(registerBookingDialogs({ purchase: () => Promise.reject(new Error('chunk')) }));
    const { notices } = await renderStock({ permissions: BOOKER });
    await expect(openBooking({ kind: 'purchase' })).resolves.toBeUndefined();
    await pageBecomes(() => expect(notices.notices).toHaveLength(1));
  });
});
