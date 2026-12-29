import { effectScope } from 'vue';
import { describe, expect, it, vi } from 'vitest';
import { useSessionStore } from '@/app/stores/session';
import { setUpApp, settle } from '@/test/app';
import { jsonResponse, noContent, withPermissions } from '@/test/fakeServer';
import { NOTIFICATIONS, READ } from '@/test/notifications/notificationsServer';
import { holdAnswers } from '@/test/pageActions';
import { useNotifications } from './source';

const MILK = { id: 1, type: 'EXPIRED', createdAt: '2026-12-26T08:00:00Z', read: false, product: { id: 1, name: 'Milk' } };
/** The list and the counter. */
const REQUESTS_OF_A_READING = 2;

describe('source of the notifications (W00.5, D70)', () => {
  it('W00.5: marking that ends with its session causes no reading for whoever shows the notifications next', async () => {
    const held = holdAnswers('POST', READ);
    const { server } = setUpApp({ before: (fake) => {
      fake.on('GET', NOTIFICATIONS, () => jsonResponse({ content: [MILK], page: 0, size: 100, totalElements: 1 }));
      fake.on('POST', READ, () => noContent());
      held.before(fake);
    } });
    useSessionStore().user = withPermissions('STOCK_READ');
    const readings = (): number => server.requestsTo('GET', NOTIFICATIONS).length / REQUESTS_OF_A_READING;

    const before = effectScope();
    const source = before.run(useNotifications) as ReturnType<typeof useNotifications>;
    await source.settled();
    const marking = source.markAllRead().catch(() => undefined);
    await vi.waitFor(() => expect(server.requestsTo('POST', READ)).toHaveLength(1));
    expect(readings()).toBe(1);

    before.stop();
    const next = effectScope();
    next.run(useNotifications);
    held.open();
    await marking;
    await settle();
    expect(readings()).toBe(2); // the first of the next one, and none more
    next.stop();
  });
});
