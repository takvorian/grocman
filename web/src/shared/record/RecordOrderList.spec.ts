import { render, screen } from '@testing-library/vue';
import { defineComponent, h, ref, useTemplateRef } from 'vue';
import { describe, expect, it, vi } from 'vitest';
import { appI18n } from '@/shared/i18n';
import { setUpApp, withSetup } from '@/test/app';
import { useRecordChanges, type RecordChanges } from './recordChanges';
import type { OrderListHandle } from './recordOrder';
import RecordOrderList from './RecordOrderList.vue';
import { useReferenceList } from './referenceList';

interface Entry {
  id: number;
  name: string;
}

/** The list alone, with the page's part of it (`revision`, `changes`) in the test's hands. */
function renderList(load: () => Promise<Entry[] | undefined>, editable = true) {
  const { pinia } = setUpApp();
  const revision = ref(0);
  let handle: OrderListHandle | null = null;
  let changes!: RecordChanges;
  render(defineComponent(() => {
    changes = useRecordChanges({ refresh: () => Promise.resolve() });
    const list = useTemplateRef<OrderListHandle>('list');
    return () => {
      handle = list.value;
      return h(RecordOrderList<Entry>, { ref: 'list', label: 'Entries', load, editable, revision: revision.value, changes,
        save: (reordered: readonly Entry[]) => Promise.resolve([...reordered]) },
      { item: ({ record, index, busy }: { record: Entry; index: number; busy: boolean }) =>
        h('button', { disabled: busy }, `${index} ${record.name}`) });
    };
  }), { global: { plugins: [pinia, appI18n] } });
  return { revision, changes: () => changes, settled: () => handle!.settled() };
}

describe('an order that is always on the page (W10.3)', () => {
  const entries: Entry[] = [{ id: 1, name: 'Fruit' }, { id: 2, name: 'Bread' }];

  it('W10.3: a row knows its position and when its own controls must wait', async () => {
    const list = renderList(() => Promise.resolve(entries));
    expect(await screen.findByRole('button', { name: '1 Bread' })).toBeEnabled();
    let finish: () => void = () => undefined;
    void list.changes().run(() => new Promise<void>((resolve) => {
      finish = resolve;
    }));
    await vi.waitFor(() => expect(screen.getByRole('button', { name: '1 Bread' })).toBeDisabled());
    finish();
    await vi.waitFor(() => expect(screen.getByRole('button', { name: '1 Bread' })).toBeEnabled());
  });

  it('W10.3, Q-SEC-7: without the permission to change it is only shown', async () => {
    renderList(() => Promise.resolve(entries), false);
    await screen.findByRole('list', { name: 'Entries' });
    expect(screen.queryByRole('button', { name: /^Move/ })).toBeNull();
    expect(screen.queryByText(appI18n.global.t('web.order.hint'))).toBeNull();
  });

  it('W10.3: the page can wait until the list has read the records again after a change', async () => {
    let answer: (records: Entry[]) => void = () => undefined;
    const load = vi.fn<() => Promise<Entry[]>>().mockResolvedValueOnce(entries).mockImplementation(() =>
      new Promise((resolve) => {
        answer = resolve;
      }));
    const list = renderList(load);
    await screen.findByRole('button', { name: '0 Fruit' });
    list.revision.value += 1;
    const done = vi.fn();
    const waiting = list.settled().then(done);
    await vi.waitFor(() => expect(load).toHaveBeenCalledTimes(2));
    expect(done).not.toHaveBeenCalled();
    answer([{ id: 1, name: 'Vegetables' }]);
    await waiting;
    expect(await screen.findByRole('button', { name: '0 Vegetables' })).toBeInTheDocument();
  });

  it('W10.3: when the page itself says why nothing was read, the list shows what it had', async () => {
    const load = vi.fn<() => Promise<Entry[] | undefined>>().mockResolvedValueOnce(entries).mockResolvedValue(undefined);
    const list = renderList(load);
    await screen.findByRole('button', { name: '0 Fruit' });
    list.revision.value += 1;
    await list.settled();
    expect(load).toHaveBeenCalledTimes(2);
    expect(screen.getByRole('button', { name: '0 Fruit' })).toBeInTheDocument();
    expect(screen.queryByRole('alert')).toBeNull();
  });
});

describe('the choices of a form (W07.2, W10.3)', () => {
  it('W10.3: after a change on the page they are read again, once a reading that runs already is done', async () => {
    setUpApp();
    const answers: ((records: number[]) => void)[] = [];
    const list = withSetup(() => useReferenceList<number>(() => new Promise((resolve) => {
      answers.push(resolve);
    })));
    const reloaded = list.reload();
    await Promise.resolve();
    expect(answers).toHaveLength(1);
    answers[0]!([1]); // read before the change
    await vi.waitFor(() => expect(answers).toHaveLength(2));
    answers[1]!([1, 2]);
    await reloaded;
    expect(list.records.value).toEqual([1, 2]);
  });
});
