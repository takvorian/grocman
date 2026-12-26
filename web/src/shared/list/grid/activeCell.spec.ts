import { describe, expect, it } from 'vitest';
import { ref } from 'vue';
import { useActiveCell } from './activeCell';

describe('the active cell of an editable table (W06.1, W06.4)', () => {
  it('W06.1, D48: once its column has left the page there is none, also when the column comes back', () => {
    const columns = ref(['name', 'quantity', 'category']);
    const { choose, chosen, tabStop } = useActiveCell(() => [1, 2], () => columns.value);
    choose({ row: 1, column: 2 });
    columns.value = ['quantity', 'name', 'category'];
    expect(chosen.value, 'it moves with its column').toEqual({ row: 1, column: 1 });
    columns.value = ['name', 'category'];
    expect(chosen.value).toBeUndefined();
    expect(tabStop.value, 'the way back into the table').toEqual({ row: 1, column: 1 });
    columns.value = ['name', 'quantity', 'category'];
    expect(chosen.value).toBeUndefined();
  });
});
