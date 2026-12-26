import { describe, expect, it, vi } from 'vitest';
import { ApiError, ErrorCode } from '@/api';
import { setUpApp, withSetup } from '@/test/app';
import { textKey } from '@/shared/i18n';
import { testUser } from '@/test/fakeServer';
import { openConfirmation } from './confirmation';
import { useDeletion, type DeletionRequest } from './deletion';

/** Answers the open question once it is shown. */
async function answer(confirmed: boolean): Promise<void> {
  await vi.waitFor(() => expect(openConfirmation().value).not.toBeNull());
  openConfirmation().value?.answer(confirmed);
}

function request(send: DeletionRequest['send']) {
  return { name: 'Milk', version: 3, send: vi.fn(send), done: vi.fn(), refresh: vi.fn() };
}

describe('deleting with the usual question (W00.7)', () => {
  it('W00.7: asks with the name, sends If-Match with the version, then runs done', async () => {
    setUpApp();
    const deletion = withSetup(() => useDeletion());
    const milk = request(() => Promise.resolve());
    const result = deletion.remove(milk);
    await vi.waitFor(() => expect(openConfirmation().value?.request.args).toEqual(['Milk']));
    await answer(true);
    expect(await result).toBe(true);
    expect(milk.send).toHaveBeenCalledWith({ 'If-Match': '"3"' });
    expect(milk.done).toHaveBeenCalledTimes(1);
    expect(milk.refresh).not.toHaveBeenCalled();
    expect(deletion.busy.value).toBe(false);
  });

  it('W00.7, W25.3: a question of its own replaces the message; title and buttons stay', async () => {
    setUpApp();
    const deletion = withSetup(() => useDeletion());
    const french = { ...request(() => Promise.resolve()),
      question: { message: textKey('web.languages.deleteMessage'), args: ['Français', '12'] } };
    const result = deletion.remove(french);
    await vi.waitFor(() => expect(openConfirmation().value?.request).toMatchObject({
      title: 'web.confirm.deleteTitle', message: 'web.languages.deleteMessage', args: ['Français', '12'],
      confirm: 'web.confirm.delete', destructive: true }));
    await answer(true);
    expect(await result).toBe(true);
  });

  it('W00.7: "cancel" sends nothing', async () => {
    setUpApp();
    const deletion = withSetup(() => useDeletion());
    const milk = request(() => Promise.resolve());
    const result = deletion.remove(milk);
    await answer(false);
    expect(await result).toBe(false);
    expect(milk.send).not.toHaveBeenCalled();
    expect(deletion.busy.value).toBe(false);
  });

  it('W00.7: a 404 means it is gone already: done runs as after a deletion', async () => {
    setUpApp();
    const deletion = withSetup(() => useDeletion());
    const milk = request(() => Promise.reject(new ApiError(404, ErrorCode.NOT_FOUND, 'Not found.')));
    const result = deletion.remove(milk);
    await answer(true);
    expect(await result).toBe(true);
    expect(milk.done).toHaveBeenCalledTimes(1);
    expect(deletion.message.value).toBeUndefined();
  });

  it.each([
    [new ApiError(409, ErrorCode.CONCURRENT_MODIFICATION, 'Changed.'),
      '“Milk” was changed meanwhile, so it was not deleted. Please check it and try again.'],
    [new ApiError(409, 'KEY_IN_USE', 'Milk is used by 3 bookings.'), 'Milk is used by 3 bookings.'],
    [new ApiError(422, 'ITEM_IN_USE', 'Still in use.'), 'Still in use.'],
  ])('W00.7: a refused deletion (%s) says why and refreshes, done does not run', async (error, text) => {
    const { session } = setUpApp({ user: testUser() });
    await session.restore(); // loads the texts
    const deletion = withSetup(() => useDeletion());
    const milk = request(() => Promise.reject(error));
    const result = deletion.remove(milk);
    await answer(true);
    expect(await result).toBe(false);
    expect(deletion.message.value).toBe(text);
    expect(milk.refresh).toHaveBeenCalledTimes(1);
    expect(milk.done).not.toHaveBeenCalled();
    deletion.dismiss();
    expect(deletion.message.value).toBeUndefined();
  });

  it('W00.7: other failures are thrown on to the global handler, the page reads again; the helper is free', async () => {
    setUpApp();
    const deletion = withSetup(() => useDeletion());
    const milk = request(() => Promise.reject(new ApiError(500, 'INTERNAL', 'Boom')));
    const result = deletion.remove(milk);
    await answer(true);
    await expect(result).rejects.toMatchObject({ status: 500 });
    expect(milk.refresh).toHaveBeenCalledTimes(1);
    expect(milk.done).not.toHaveBeenCalled();
    expect(deletion.busy.value).toBe(false);
  });

  it('W00.7: a double click asks once and sends once', async () => {
    setUpApp();
    const deletion = withSetup(() => useDeletion());
    const milk = request(() => Promise.resolve());
    const first = deletion.remove(milk);
    const second = deletion.remove(milk);
    expect(await second).toBe(false);
    await answer(true);
    expect(await first).toBe(true);
    await new Promise((resolve) => setTimeout(resolve, 0));
    expect(openConfirmation().value).toBeNull();
    expect(milk.send).toHaveBeenCalledTimes(1);
  });
});
