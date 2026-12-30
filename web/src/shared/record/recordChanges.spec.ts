import { screen } from '@testing-library/vue';
import { describe, expect, it, vi } from 'vitest';
import { ApiError } from '@/api';
import { openConfirmation } from '@/shared/composables/confirmation';
import { serverFieldMessage } from '@/shared/form';
import { appI18n, textKey } from '@/shared/i18n';
import { settle, setUpApp, withSetup } from '@/test/app';
import { useRecordActions, type ActionableRecord } from './recordActions';
import { useRecordChanges, type FieldChange, type RecordChangesOptions } from './recordChanges';
import { useRecordOrder } from './recordOrder';

const refusal = (status: number, code: string, detail = `detail of ${code}`) => new ApiError(status, code, detail);

function setUp(options: Partial<RecordChangesOptions> = {}) {
  setUpApp();
  const refresh = vi.fn(() => Promise.resolve());
  return { refresh, changes: withSetup(() => useRecordChanges({ refresh, ...options })) };
}

async function answer(confirmed: boolean): Promise<void> {
  await vi.waitFor(() => expect(openConfirmation().value).not.toBeNull());
  openConfirmation().value?.answer(confirmed);
}

describe('changes of listed records (W00.7, W08.1)', () => {
  it('W00.7: one change at a time; a second one is dropped while the first runs', async () => {
    const { changes, refresh } = setUp();
    let finish: () => void = () => undefined;
    const first = changes.run(() => new Promise<void>((resolve) => {
      finish = resolve;
    }));
    await vi.waitFor(() => expect(changes.busy.value).toBe(true));
    const second = vi.fn(() => Promise.resolve());
    await changes.run(second);
    expect(await changes.remove({ name: 'Milk', version: 0, send: second, done: second, refresh })).toBe(false);
    finish();
    await first;
    expect(second).not.toHaveBeenCalled();
    expect(changes.busy.value).toBe(false);
    expect(refresh).not.toHaveBeenCalled();
  });

  it.each([
    ['CONCURRENT_MODIFICATION', 409, 'web.record.change.conflict'], ['ORDER_MISMATCH', 409, 'web.record.change.conflict'],
    ['NOT_FOUND', 404, 'web.record.change.gone'], ['OTHER', 422, 'detail of OTHER'],
  ])('W00.7: a refusal (%s) says why and reads the records again; the next change takes the message away', async (code,
    status, message) => {
    const { changes, refresh } = setUp();
    await changes.run(() => Promise.reject(refusal(status, code)));
    expect(changes.message.value).toBe(message.startsWith('web.') ? appI18n.global.t(message) : message);
    expect(refresh).toHaveBeenCalledTimes(1);
    await changes.run(() => Promise.resolve());
    expect(changes.message.value).toBeUndefined();
  });

  it('W00.7: the page may name its conflicts and handle a missing record itself', async () => {
    const notFound = vi.fn(() => Promise.resolve());
    const { changes, refresh } = setUp({ conflict: textKey('web.keys.keys.conflict'), conflictCodes: ['KEY_ORDER_MISMATCH'],
      notFound });
    await changes.run(() => Promise.reject(refusal(409, 'KEY_ORDER_MISMATCH')));
    expect(changes.message.value).toBe(appI18n.global.t('web.keys.keys.conflict'));
    await changes.run(() => Promise.reject(refusal(404, 'NOT_FOUND')));
    expect(notFound).toHaveBeenCalledTimes(1);
    expect(refresh).toHaveBeenCalledTimes(1);
    changes.show({ key: textKey('web.record.change.gone') });
    expect(changes.message.value).toBe(appI18n.global.t('web.record.change.gone'));
    changes.dismiss();
    expect(changes.message.value).toBeUndefined();
  });

  it('W00.7: a server error is not explained here but goes on to the global handler; the records are read again', async () => {
    const { changes, refresh } = setUp();
    await expect(changes.run(() => Promise.reject(refusal(500, 'INTERNAL_ERROR')))).rejects.toThrow();
    expect(changes.message.value).toBeUndefined();
    expect(changes.busy.value).toBe(false);
    expect(refresh).toHaveBeenCalledTimes(1);
  });

  it.each([
    ['network', ApiError.network(), 1], ['timeout', ApiError.timeout(), 1], ['5xx', refusal(503, 'UNAVAILABLE'), 1],
    ['session ended', refusal(401, 'UNAUTHENTICATED'), 0], ['new password', refusal(403, 'PASSWORD_CHANGE_REQUIRED'), 0],
    ['a defect', new Error('a defect'), 0],
  ])('W00.7: after a failure (%s) a change and a deletion read again only if the answer was lost, once', async (_case,
    failure, times) => {
    const { changes, refresh } = setUp();
    await expect(changes.run(() => Promise.reject(failure))).rejects.toBe(failure);
    expect(refresh).toHaveBeenCalledTimes(times);
    const milk = { name: 'Milk', version: 0, send: () => Promise.reject(failure), done: vi.fn(), refresh: vi.fn() };
    const deleted = changes.remove(milk);
    const outcome = expect(deleted).rejects.toBe(failure);
    await answer(true);
    await outcome;
    expect(milk.refresh).toHaveBeenCalledTimes(times);
    expect(milk.done).not.toHaveBeenCalled();
    expect(refresh).toHaveBeenCalledTimes(times); // the deletion has a reading of its own
    expect(changes.busy.value).toBe(false);
  });

  it('W00.7: when the records cannot be read after a lost answer either, only the change fails, and no loop starts',
    async () => {
      const refresh = vi.fn(() => Promise.reject(ApiError.network()));
      const { changes } = setUp({ refresh });
      const failure = ApiError.network();
      await expect(changes.run(() => Promise.reject(failure))).rejects.toBe(failure);
      await settle();
      expect(refresh).toHaveBeenCalledTimes(1);
      expect(changes.message.value).toBeUndefined();
    });

  it('Q-I18N-3: after a language switch a server text of the old language is not shown any more', async () => {
    const { changes } = setUp();
    await changes.run(() => Promise.reject(refusal(422, 'OTHER', 'English reason')));
    expect(changes.message.value).toBe('English reason');
    appI18n.global.locale.value = 'de';
    await vi.waitFor(() => expect(changes.message.value).not.toBe('English reason'));
    expect(changes.message.value).not.toBeUndefined();
  });
});

describe('the order of records (W08.1, W10.3, W22.2)', () => {
  it('W08.1: shows the new order at once, then the saved records; tells the page both', async () => {
    const { changes } = setUp();
    const saved = vi.fn();
    const save = vi.fn((sent: readonly string[]) => {
      expect(order.records.value).toEqual(['b', 'a', 'c']);
      return Promise.resolve(sent.map((name) => name.toUpperCase()));
    });
    const order = withSetup(() => useRecordOrder<string>({ changes, load: () => Promise.resolve(['a', 'b', 'c']), save,
      saved }));
    await order.read();
    await order.move(0, 1);
    expect(order.records.value).toEqual(['B', 'A', 'C']);
    expect(saved).toHaveBeenCalledWith(['a', 'b', 'c'], ['B', 'A', 'C']);
  });

  it('W08.1: puts the previous order back when saving fails', async () => {
    const { changes } = setUp();
    const order = withSetup(() => useRecordOrder<string>({ changes, load: () => Promise.resolve(['a', 'b']),
      save: () => Promise.reject(refusal(500, 'INTERNAL_ERROR')) }));
    await order.read();
    await expect(order.move(0, 1)).rejects.toThrow();
    expect(order.records.value).toEqual(['a', 'b']);
  });

  it.each([
    ['network', ApiError.network(), 1], ['timeout', ApiError.timeout(), 1], ['5xx', refusal(503, 'UNAVAILABLE'), 1],
    ['session', refusal(401, 'UNAUTHENTICATED'), 0],
  ])('W10.3: only after a lost answer to an order the records are read again unasked (%s)', async (_case, failure, times) => {
    const { changes, refresh } = setUp();
    const order = withSetup(() => useRecordOrder<string>({ changes, load: () => Promise.resolve(['a', 'b']),
      save: () => Promise.reject(failure) }));
    await order.read();
    await order.move(0, 1).catch(() => undefined);
    expect(refresh).toHaveBeenCalledTimes(times);
    expect(order.records.value).toEqual(['a', 'b']);
  });

  it('W08.1: a move while another change runs changes nothing', async () => {
    const { changes } = setUp();
    void changes.run(() => new Promise<void>(() => undefined));
    await vi.waitFor(() => expect(changes.busy.value).toBe(true));
    const save = vi.fn();
    const order = withSetup(() => useRecordOrder<string>({ changes, load: () => Promise.resolve(['a', 'b']), save }));
    await order.read();
    await order.move(0, 1);
    expect(save).not.toHaveBeenCalled();
    expect(order.records.value).toEqual(['a', 'b']);
  });

  /** An order whose answers the test gives: `answers[i]` belongs to the i-th reading or saving. */
  function heldOrder() {
    const { changes } = setUp();
    const reads: ((records: string[]) => void)[] = [];
    const saves: ((records: string[]) => void)[] = [];
    const held = (answers: ((records: string[]) => void)[]) => vi.fn(() => new Promise<string[]>((resolve) => {
      answers.push(resolve);
    }));
    const save = held(saves);
    return { changes, reads, saves, save,
      order: withSetup(() => useRecordOrder<string>({ changes, load: held(reads), save })) };
  }

  it('W08.1: while the records are being read the order is blocked, so no late answer puts the old one back', async () => {
    const { changes, order, reads, save } = heldOrder();
    const first = order.read();
    expect(order.busy.value).toBe(true);
    await vi.waitFor(() => expect(reads).toHaveLength(1));
    reads[0]?.(['a', 'b']);
    await first;
    expect(order.busy.value).toBe(false);
    void order.read(); // the panel saved a record
    await order.move(0, 1);
    expect(save).not.toHaveBeenCalled(); // it would name the versions from before
    expect(changes.busy.value).toBe(false);
  });

  it('W08.1: records asked for while an order is saved are read after the answer; the latest reading counts', async () => {
    const { order, reads, saves } = heldOrder();
    const first = order.read();
    await vi.waitFor(() => expect(reads).toHaveLength(1));
    reads[0]?.(['a', 'b']);
    await first;
    const move = order.move(0, 1);
    const again = [order.read(), order.read()];
    await Promise.resolve();
    expect(reads).toHaveLength(1);
    saves[0]?.(['b', 'a']);
    await move;
    await vi.waitFor(() => expect(reads).toHaveLength(2));
    expect(order.records.value).toEqual(['b', 'a']);
    expect(order.busy.value).toBe(true);
    reads[1]?.(['b', 'a', 'c']);
    await Promise.all(again);
    expect(order.records.value).toEqual(['b', 'a', 'c']);
    expect(order.busy.value).toBe(false);
  });
});

describe('the menu of a listed record (W07.4, W08.3)', () => {
  const record: ActionableRecord = { id: 7, name: 'Pantry', version: 3, active: true };

  function setUpActions(remove: () => Promise<unknown>, withActivation = true) {
    setUpApp();
    const chosen = { dropDeleted: vi.fn(() => Promise.resolve()), takeOwnChanges: vi.fn() };
    const refresh = vi.fn(() => Promise.resolve());
    const changes = withSetup(() => useRecordChanges({ refresh }));
    const save = vi.fn((current: ActionableRecord, active: boolean) =>
      Promise.resolve({ ...current, active, version: current.version + 1 }));
    const load = vi.fn(() => Promise.resolve({ ...record, version: 8 }));
    const actions = withSetup(() => useRecordActions<ActionableRecord>({
      chosen, section: { changes, refresh }, remove, isUsed: ({ id }) => id === 1,
      activation: withActivation ? { inUseCode: 'IN_USE', load, save } : undefined }));
    const choose = (id: string, of = record) => {
      const entry = actions.entries(of).find((candidate) => candidate.id === id);
      if (entry?.kind !== 'action') {
        throw new Error(`no action ${id}`);
      }
      entry.select();
    };
    return { actions, changes, chosen, refresh, save, load, choose };
  }

  const idsOf = (entries: { id: string }[]) => entries.map(({ id }) => id);

  it('W08.3: activate or deactivate by the state; delete only an unused record; without activation only delete', () => {
    const { actions } = setUpActions(() => Promise.resolve());
    expect(idsOf(actions.entries(record))).toEqual(['deactivate', 'separator', 'delete']);
    expect(idsOf(actions.entries({ ...record, active: false }))).toEqual(['activate', 'separator', 'delete']);
    expect(idsOf(actions.entries({ ...record, id: 1 }))).toEqual(['deactivate']);
    const { actions: deletionOnly } = setUpActions(() => Promise.resolve(), false);
    expect(idsOf(deletionOnly.entries(record))).toEqual(['delete']);
    expect(deletionOnly.entries({ ...record, id: 1 })).toEqual([]);
  });

  it('W08.3: deactivating hands the new version to the panel and reads the lists again', async () => {
    const { chosen, refresh, choose } = setUpActions(() => Promise.resolve());
    choose('deactivate');
    await vi.waitFor(() => expect(refresh).toHaveBeenCalledTimes(1));
    expect(chosen.takeOwnChanges).toHaveBeenCalledWith([record], [{ ...record, active: false, version: 4 }]);
  });

  it('W08.3, Q-UX-1: an action dropped while another runs does not end the running one', async () => {
    let finish: () => void = () => undefined;
    const { actions, changes, save, choose } = setUpActions(() => new Promise<void>((resolve) => {
      finish = resolve;
    }));
    choose('delete');
    await answer(true);
    await vi.waitFor(() => expect(changes.busy.value).toBe(true));
    choose('deactivate');
    await settle();
    expect(actions.running.value).toBe(true);
    finish();
    await vi.waitFor(() => expect(actions.running.value).toBe(false));
    expect(save).not.toHaveBeenCalled();
  });

  it('W08.3: a deletion refused as "in use" offers to deactivate the record as it is now', async () => {
    const { actions, changes, save, choose } = setUpActions(() => Promise.reject(refusal(409, 'IN_USE')));
    choose('delete');
    await answer(true);
    await vi.waitFor(() => expect(actions.deactivateInstead.value).toBeDefined());
    expect(changes.message.value).toBe('detail of IN_USE');
    await vi.waitFor(() => expect(changes.busy.value).toBe(false));
    await actions.deactivateInstead.value?.();
    expect(save).toHaveBeenCalledWith({ ...record, version: 8 }, false);
    expect(actions.deactivateInstead.value).toBeUndefined();
    expect(changes.message.value).toBeUndefined();
  });

  it('W08.3: the offer goes with its message; another refusal of the list (its order) does not bring it back', async () => {
    const { actions, changes, choose } = setUpActions(() => Promise.reject(refusal(409, 'IN_USE')));
    choose('delete');
    await answer(true);
    await vi.waitFor(() => expect(actions.deactivateInstead.value).toBeDefined());
    await vi.waitFor(() => expect(changes.busy.value).toBe(false));
    await changes.run(() => Promise.reject(refusal(409, 'ORDER_MISMATCH')));
    expect(changes.message.value).toBeDefined();
    expect(actions.deactivateInstead.value).toBeUndefined();
  });

  it.each([['another refusal', 'CONCURRENT_MODIFICATION', record], ['an inactive record', 'IN_USE',
    { ...record, active: false }]])('W08.3: nothing is offered after %s', async (_name, code, of) => {
    const { actions, changes, choose } = setUpActions(() => Promise.reject(refusal(409, code)));
    choose('delete', of);
    await answer(true);
    await vi.waitFor(() => expect(changes.message.value).toBeDefined());
    expect(actions.deactivateInstead.value).toBeUndefined();
  });

  it('W07.4: after deleting, the panel goes before the lists are read', async () => {
    const { chosen, refresh, choose } = setUpActions(() => Promise.resolve());
    choose('delete');
    await answer(true);
    await vi.waitFor(() => expect(refresh).toHaveBeenCalledTimes(1));
    expect(chosen.dropDeleted).toHaveBeenCalledWith(7);
    expect(chosen.dropDeleted.mock.invocationCallOrder[0]).toBeLessThan(refresh.mock.invocationCallOrder[0] ?? 0);
    expect(screen.queryByRole('alert')).toBeNull();
  });
});

describe('a change that takes its value from a field (W10.1)', () => {
  const file = (): { shown: string[]; field: FieldChange } => {
    const shown: string[] = [];
    return { shown, field: {
      messagesOf: (error, language) => error.errorsOf('file').map((message) => serverFieldMessage(message, language)),
      show: (messages) => void shown.push(messages.map(({ code }) => code).join()),
    } };
  };
  const refusedFile = () => new ApiError(400, 'VALIDATION_FAILED', 'Invalid', [
    { field: 'file', code: 'FILE_EMPTY', message: 'The file is empty.' }]);

  it('W10.1: a refusal of the value is said at the field only; the records are not read again', async () => {
    const refused = vi.fn();
    const { changes, refresh } = setUp({ refused });
    const { field, shown } = file();
    await changes.run(() => Promise.reject(refusedFile()), field);
    expect(shown).toEqual(['', 'FILE_EMPTY']); // taken away at the start, then the new one
    expect(changes.message.value).toBeUndefined();
    expect(refresh).not.toHaveBeenCalled();
    expect(refused).toHaveBeenCalledWith(expect.objectContaining({ text: 'The file is empty.' }));
    await changes.run(() => Promise.resolve(), field);
    expect(shown).toEqual(['', 'FILE_EMPTY', '']);
  });

  it('W10.1: any other refusal is said as always, and the records are read again', async () => {
    const { changes, refresh } = setUp();
    const { field, shown } = file();
    await changes.run(() => Promise.reject(refusal(409, 'CONCURRENT_MODIFICATION')), field);
    expect(shown).toEqual(['']);
    expect(changes.message.value).toBe(appI18n.global.t('web.record.change.conflict'));
    expect(refresh).toHaveBeenCalledTimes(1);
  });
});
