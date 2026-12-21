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

  it('W00.7: other failures are thrown on as before, and gone is reported once', async () => {
    const onGone = vi.fn();
    const record = withSetup(() => useRoutedRecord(onGone));
    await expect(record.load(() => Promise.reject(new ApiError(500, 'INTERNAL_ERROR', 'Boom.'))))
      .rejects.toMatchObject({ status: 500 });
    expect(record.state.value).toBe('loading');
    expect(await record.load(() => Promise.resolve(1))).toBe(1);
    expect(record.state.value).toBe('ready');
    const notFound = new ApiError(404, ErrorCode.NOT_FOUND, 'Not found.');
    await expect(record.guard(() => Promise.reject(notFound))).rejects.toBe(notFound);
    expect(await record.run(() => Promise.reject(notFound))).toBeUndefined();
    record.markGone();
    expect(record.gone.value).toBe(true);
    expect(onGone).toHaveBeenCalledOnce();
  });
});
