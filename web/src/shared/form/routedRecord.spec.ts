import { screen } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { ApiError, ErrorCode } from '@/api';
import { FEATURES } from '@/app/features/registry';
import { renderApp, withSetup } from '@/test/app';
import { demoFeature } from '@/test/demo/demoFeature';
import { demoItem, installDemoServer, type DemoItem } from '@/test/demo/demoServer';
import { testUser } from '@/test/fakeServer';
import { useRoutedRecord } from './routedRecord';

const GONE_TEXT = 'This entry does not exist (any more); someone may have deleted it.';

async function renderDemo(path: string, items: DemoItem[]) {
  const errors = vi.spyOn(console, 'error').mockImplementation(() => undefined);
  const app = await renderApp(path, {
    user: testUser(), features: [...FEATURES, demoFeature],
    before: (server) => installDemoServer(server, items),
  });
  return { ...app, errors, user: userEvent.setup() };
}

afterEach(() => {
  vi.restoreAllMocks();
});

describe('routed record of an edit page (W00.7)', () => {
  it('W00.7: an edit page of a record that does not exist says so, with the way back; no notice, no uncaught error',
    async () => {
      const { notices, errors, user, router } = await renderDemo('/demo/99', [demoItem(7)]);
      expect(await screen.findByRole('heading', { level: 1, name: 'Not found' })).toHaveFocus();
      expect(screen.getByText(GONE_TEXT)).toBeInTheDocument();
      expect(screen.queryByText('Loading the item')).toBeNull();
      expect(screen.queryByRole('textbox', { name: 'Name' })).toBeNull();
      expect(notices.notices).toEqual([]);
      expect(errors).not.toHaveBeenCalled();
      await user.click(screen.getByRole('link', { name: 'Back to the list' }));
      await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('demoList'));
    });

  it('W00.7: saving a record deleted meanwhile ends in the same state, and leaving does not ask about the input',
    async () => {
      const items = [demoItem(7, { name: 'Butter' })];
      const { notices, errors, user, router } = await renderDemo('/demo/7', items);
      const name = await screen.findByRole('textbox', { name: 'Name' });
      await vi.waitFor(() => expect(name).toHaveValue('Butter'));
      await user.clear(name);
      await user.type(name, 'Margarine');
      items.splice(0, 1); // someone else deleted it
      await user.click(screen.getByRole('button', { name: 'Save' }));
      expect(await screen.findByRole('heading', { level: 1, name: 'Not found' })).toBeInTheDocument();
      expect(notices.notices).toEqual([]);
      expect(errors).not.toHaveBeenCalled();
      await user.click(screen.getByRole('link', { name: 'Back to the list' }));
      await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('demoList'));
      expect(screen.queryByRole('dialog')).toBeNull(); // no question about unsaved changes
    });

  it('W00.7: loading ends in gone (404, 400) or failed (other answers); session answers and bugs are thrown on',
    async () => {
      const onGone = vi.fn();
      const reload = vi.fn(() => Promise.resolve());
      const record = withSetup(() => useRoutedRecord({ reload, onGone }));
      expect(await record.load(() => Promise.reject(new ApiError(500, 'INTERNAL_ERROR', 'Boom.')))).toBeUndefined();
      expect(record.state.value).toBe('failed');
      expect(record.unavailable.value).toBe(true);
      await record.retry();
      expect(reload).toHaveBeenCalledOnce();
      expect(record.state.value).toBe('loading');
      const signedOut = new ApiError(401, ErrorCode.UNAUTHENTICATED, 'Sign in.');
      await expect(record.load(() => Promise.reject(signedOut))).rejects.toBe(signedOut);
      await expect(record.load(() => Promise.reject(new TypeError('bug')))).rejects.toThrow('bug');
      expect(await record.load(() => Promise.resolve(1))).toBe(1);
      expect(record.state.value).toBe('ready');
      expect(record.unavailable.value).toBe(false);
      const notFound = new ApiError(404, ErrorCode.NOT_FOUND, 'Not found.');
      await expect(record.guard(() => Promise.reject(notFound))).rejects.toBe(notFound);
      expect(record.gone.value).toBe(true);
      expect(await record.run(() => Promise.reject(notFound))).toBeUndefined();
      const other = new ApiError(409, ErrorCode.CONCURRENT_MODIFICATION, 'Changed.');
      await expect(record.run(() => Promise.reject(other))).rejects.toBe(other);
      record.markGone();
      expect(onGone).toHaveBeenCalledOnce();
      const invalid = withSetup(() => useRoutedRecord({ reload }));
      await invalid.load(() => Promise.reject(new ApiError(400, ErrorCode.VALIDATION_FAILED, 'Invalid.')));
      expect(invalid.state.value).toBe('gone');
    });
});
