import { describe, expect, it, vi } from 'vitest';
import { setUpApp } from '@/test/app';
import { problemResponse, testUser } from '@/test/fakeServer';
import { createViewMemory, VIEW_CONTENT_MAX_LENGTH } from './viewMemory';

const PATH = '/api/v1/me/views/test.list';

function memory(onFailure = vi.fn()) {
  return { onFailure, view: createViewMemory('test.list', { delayMs: 0, onFailure }) };
}

describe('remembered view state (Q-UX-2)', () => {
  it('Q-UX-2: nothing stored is no error; an unchanged state is not sent again', async () => {
    const { server } = setUpApp({ user: testUser() });
    const { view, onFailure } = memory();
    expect(await view.load()).toBeUndefined();
    view.save({ size: 50 });
    await vi.waitFor(() => expect(server.views.get('test.list')?.content).toEqual({ size: 50 }));
    view.save({ size: 50 });
    view.flush();
    await new Promise((resolve) => setTimeout(resolve, 20));
    expect(server.requestsTo('PUT', PATH)).toHaveLength(1);
    expect(onFailure).not.toHaveBeenCalled();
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
});
