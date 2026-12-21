import { afterEach, describe, expect, it, vi } from 'vitest';
import { setUpApp } from '@/test/app';
import { problemResponse, testUser } from '@/test/fakeServer';
import { createViewMemory, flushViewSaves, VIEW_CONTENT_MAX_LENGTH } from './viewMemory';

const PATH = '/api/v1/me/views/test.list';

function memory(onFailure = vi.fn()) {
  return { onFailure, view: createViewMemory('test.list', { delayMs: 0, onFailure }) };
}

describe('remembered view state (Q-UX-2)', () => {
  afterEach(() => {
    vi.useRealTimers();
  });

  it('Q-UX-2: nothing stored is no error; an unchanged state is not sent again', async () => {
    const { server } = setUpApp({ user: testUser() });
    const { view, onFailure } = memory();
    expect(await view.load()).toBeUndefined(); // the server's 200 with only the view key
    view.save({ size: 50 });
    await vi.waitFor(() => expect(server.views.get('test.list')?.content).toEqual({ size: 50 }));
    // nothing was stored, so the first save sends no version
    expect(await server.requestsTo('PUT', PATH)[0]?.clone().json()).toEqual({ content: { size: 50 } });
    view.save({ size: 50 });
    await flushViewSaves(); // sends whatever is pending and waits for it
    expect(server.requestsTo('PUT', PATH)).toHaveLength(1);
    expect(onFailure).not.toHaveBeenCalled();
  });

  it('Q-UX-2: saves are debounced: changes within the pause send one PUT with the last state', async () => {
    const { server } = setUpApp({ user: testUser() });
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });
    const view = createViewMemory('test.list', { delayMs: 1000, onFailure: vi.fn() });
    view.save({ size: 25 });
    vi.advanceTimersByTime(999);
    view.save({ size: 50 });
    vi.advanceTimersByTime(999);
    view.save({ size: 100 });
    vi.advanceTimersByTime(999);
    expect(server.requestsTo('PUT', PATH)).toHaveLength(0);
    vi.advanceTimersByTime(1);
    vi.useRealTimers();
    await flushViewSaves();
    expect(server.requestsTo('PUT', PATH)).toHaveLength(1);
    expect(server.views.get('test.list')?.content).toEqual({ size: 100 });
  });

  it('Q-UX-2: closing or reloading the tab sends a pending save at once, as keepalive request', async () => {
    const { server } = setUpApp({ user: testUser() });
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });
    const view = createViewMemory('test.list', { delayMs: 1000, onFailure: vi.fn() });
    view.save({ size: 100 });
    vi.advanceTimersByTime(10);
    window.dispatchEvent(new Event('pagehide'));
    vi.useRealTimers();
    await vi.waitFor(() => expect(server.requestsTo('PUT', PATH)).toHaveLength(1));
    expect(server.requestsTo('PUT', PATH)[0]?.keepalive).toBe(true);
    expect(server.views.get('test.list')?.content).toEqual({ size: 100 });
    window.dispatchEvent(new Event('pageshow'));
  });

  it('Q-UX-2: a page restored from the back/forward cache reports a failed save again', async () => {
    const { server } = setUpApp({ user: testUser(),
      before: (fake) => fake.on('PUT', PATH, () => problemResponse(500, 'INTERNAL', 'Boom')) });
    const { view, onFailure } = memory();
    view.save({ size: 25 });
    window.dispatchEvent(new Event('pagehide'));
    await vi.waitFor(() => expect(server.requestsTo('PUT', PATH)).toHaveLength(1));
    await new Promise((resolve) => setTimeout(resolve, 10)); // the failed answer arrived
    expect(onFailure).not.toHaveBeenCalled(); // leaving: nothing to report
    window.dispatchEvent(new Event('pageshow'));
    view.save({ size: 50 });
    await vi.waitFor(() => expect(onFailure).toHaveBeenCalledOnce());
  });

  it('Q-UX-2: a state too large for the server keeps sort, size and columns and drops the filters', async () => {
    const { server } = setUpApp({ user: testUser() });
    const { view } = memory();
    await view.load();
    view.save({ size: 50, filters: { text: 'x'.repeat(VIEW_CONTENT_MAX_LENGTH) } });
    await vi.waitFor(() => expect(server.views.get('test.list')?.content).toEqual({ size: 50 }));
  });

  it('Q-UX-2: a view that cannot be read is reported once and the list goes on without it', async () => {
    const { server } = setUpApp({ user: testUser(),
      before: (fake) => fake.on('GET', PATH, () => problemResponse(500, 'INTERNAL', 'Boom')) });
    const { view, onFailure } = memory();
    expect(await view.load()).toBeUndefined();
    server.on('PUT', PATH, () => problemResponse(500, 'INTERNAL', 'Boom'));
    view.save({ size: 50 });
    await vi.waitFor(() => expect(server.requestsTo('PUT', PATH)).toHaveLength(1));
    expect(onFailure).toHaveBeenCalledTimes(1);
  });

  it('Q-UX-2: someone saving all the time (409 twice in a row) is given up after one retry', async () => {
    const { server } = setUpApp({ user: testUser() });
    server.on('PUT', PATH, () => problemResponse(409, 'CONCURRENT_MODIFICATION', 'Changed.'));
    const { view, onFailure } = memory();
    await view.load();
    view.save({ size: 50 });
    await vi.waitFor(() => expect(onFailure).toHaveBeenCalledTimes(1));
    expect(server.requestsTo('PUT', PATH)).toHaveLength(2);
  });

  it('Q-UX-2: an ended session is not reported (the application shows the sign-in page)', async () => {
    const { server } = setUpApp({ user: testUser() });
    server.on('PUT', PATH, () => problemResponse(401, 'UNAUTHENTICATED', 'Sign in.'));
    const { view, onFailure } = memory();
    view.save({ size: 50 });
    await vi.waitFor(() => expect(server.requestsTo('PUT', PATH)).toHaveLength(1));
    await new Promise((resolve) => setTimeout(resolve, 20));
    expect(onFailure).not.toHaveBeenCalled();
  });

  it('Q-UX-2: flushViewSaves sends a pending save at once and waits for it; its failure is not reported', async () => {
    const { server } = setUpApp({ user: testUser() });
    server.on('PUT', PATH, () => problemResponse(500, 'INTERNAL', 'Boom'));
    const onFailure = vi.fn();
    const view = createViewMemory('test.list', { delayMs: 60_000, onFailure });
    view.save({ size: 50 });
    await flushViewSaves();
    expect(server.requestsTo('PUT', PATH)).toHaveLength(1);
    expect(onFailure).not.toHaveBeenCalled();
    await flushViewSaves(); // nothing pending any more
    expect(server.requestsTo('PUT', PATH)).toHaveLength(1);
  });
});
