import { screen } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { ApiError, ErrorCode } from '@/api';
import { FEATURES } from '@/app/features/registry';
import { renderApp, withSetup } from '@/test/app';
import { demoFeature } from '@/test/demo/demoFeature';
import { demoItem, installDemoServer, type DemoItem } from '@/test/demo/demoServer';
import { testUser } from '@/test/fakeServer';
import { NO_RECORD_ID, parseRecordId, useRoutedRecord } from './routedRecord';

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

  it('M1-W0 (8) W00.7: a route id is a safe positive integer in canonical form, never a rounded number', () => {
    expect(parseRecordId('7')).toBe(7);
    expect(parseRecordId('9007199254740991')).toBe(Number.MAX_SAFE_INTEGER);
    for (const invalid of ['99999999999999999999', '9007199254740992', '007', '0', '-1', '1.5', '1e3', ' 7', '7 ', '',
      '０７', undefined, ['7'], 7]) {
      expect(parseRecordId(invalid)).toBeUndefined();
    }
  });

  it('M1-W0 (8) W00.7: a record whose id parameter is not canonical is gone at once and sends nothing', async () => {
    const onGone = vi.fn();
    const request = vi.fn(() => Promise.resolve(1));
    const record = withSetup(() => useRoutedRecord({ idParam: '99999999999999999999', reload: vi.fn(), onGone }));
    expect(record.state.value).toBe('gone');
    expect(record.unavailable.value).toBe(true);
    expect(record.id).toBe(NO_RECORD_ID);
    expect(await record.load(request)).toBeUndefined();
    expect(await record.run(request)).toBeUndefined();
    // M1-W0 (8): through the same path as a 404 answer of the server.
    await expect(record.guard(request)).rejects.toMatchObject({ status: 404, code: ErrorCode.NOT_FOUND });
    expect(request).not.toHaveBeenCalled();
    expect(onGone).not.toHaveBeenCalled(); // nothing was loaded into the page yet
    const valid = withSetup(() => useRoutedRecord({ idParam: '42', reload: vi.fn() }));
    expect(valid.id).toBe(42);
    expect(valid.state.value).toBe('loading');
    const creating = withSetup(() => useRoutedRecord({ reload: vi.fn() }));
    expect(creating.id).toBe(NO_RECORD_ID);
    expect(creating.state.value).toBe('loading');
  });
});
