import { screen } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { defineComponent, h, type Component } from 'vue';
import { defineFeature } from '@/app/features/feature';
import { textKey } from '@/shared/i18n';
import { renderApp } from '@/test/app';
import { testUser } from '@/test/fakeServer';
import { downloadText } from './csv';
import DataTable from './DataTable.vue';
import { useListView } from './useListView';

vi.mock('./csv', async (original) => ({ ...await original<object>(), downloadText: vi.fn() }));

interface Row {
  id: number;
  name: string;
  amount: number;
}

/** A list whose second column is named at run time ("At most {0} characters are allowed." filled with 7). */
const LabelledList = defineComponent({
  setup() {
    const list = useListView({
      viewKey: 'test.labelled',
      title: textKey('web.list.exportCsv'),
      columns: [
        { key: 'name' as const, label: textKey('web.form.save'), value: (row: Row) => row.name, hideable: false },
        { key: 'amount', label: textKey('web.form.maxLength'), labelArgs: [7], type: 'number',
          value: (row: Row) => row.amount },
      ],
      rowKey: (row: Row) => row.id,
      load: () => Promise.resolve({ content: [{ id: 1, name: 'One', amount: 2 }], page: 0, size: 25,
        totalElements: 1 }),
    });
    // the generic component as a plain one: this test only needs its rendering
    return () => h(DataTable as Component, { list });
  },
});

const labelledFeature = defineFeature({ name: 'labelled', routes: [{ path: 'labelled', name: 'labelled',
  component: LabelledList }] });

describe('column labels with arguments (W25.1: columns known at run time)', () => {
  it('W00.6: labelArgs fill the column head, the column chooser and the CSV header', async () => {
    await renderApp('/labelled', { user: testUser(), features: [labelledFeature] });
    const user = userEvent.setup({ delay: null });
    expect(await screen.findByRole('columnheader', { name: 'At most 7 characters are allowed.' })).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Columns' }));
    expect(screen.getByRole('checkbox', { name: 'At most 7 characters are allowed.' })).toBeInTheDocument();
    await user.keyboard('{Escape}');
    await user.click(screen.getByRole('button', { name: 'Export CSV' }));
    await vi.waitFor(() => expect(downloadText).toHaveBeenCalled());
    const [, content] = vi.mocked(downloadText).mock.calls[0] ?? [];
    expect(content?.split('\r\n')[0]).toContain('At most 7 characters are allowed.');
  });
});
