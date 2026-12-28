import { describe, expect, it } from 'vitest';
import { shallowRef } from 'vue';
import { useRowMarks } from './rowMarks';

interface Row {
  id: string;
  below?: Row[];
}

const row = (id: string, ...below: string[]): Row => ({ id, below: below.map((name) => ({ id: name })) });

function marksOf(...rows: Row[]) {
  const shown = shallowRef<readonly Row[]>(rows);
  return { shown, marks: useRowMarks(shown, { rowKey: ({ id }) => id, subRows: ({ below = [] }) => below }) };
}
const ids = (rows: readonly Row[]): string[] => rows.map(({ id }) => id);

describe('useRowMarks (W03.4, W03.8)', () => {
  it('W03.4: marks rows and rows below them, and gives them in the order of the list', () => {
    const { shown, marks } = marksOf(row('a', 'a1', 'a2'), row('b'));
    marks.setMarked(shown.value[1] as Row, true);
    marks.setMarked({ id: 'a2' }, true);
    expect(ids(marks.rows.value)).toEqual(['a2', 'b']);
    marks.setMarked({ id: 'b' }, false);
    expect(ids(marks.rows.value)).toEqual(['a2']);
    expect(marks.isMarked({ id: 'a2' })).toBe(true);
  });

  it('W03.8: "all" are the rows of the page, not those below them', () => {
    const { shown, marks } = marksOf(row('a', 'a1'), row('b'));
    expect(marks.all.value).toBe(false);
    marks.setAll(true);
    expect(marks.all.value).toBe(true);
    expect(ids(marks.rows.value)).toEqual(['a', 'b']);
    marks.setMarked({ id: 'a1' }, true);
    marks.setAll(false);
    expect(ids(marks.rows.value)).toEqual(['a1']);
    marks.clear();
    expect(marks.rows.value).toEqual([]);
    shown.value = [];
    expect(marks.all.value).toBe(false);
  });

  it('W03.4: a mark goes with its row and does not come back with it', () => {
    const { shown, marks } = marksOf(row('a', 'a1'), row('b'));
    marks.setAll(true);
    marks.setMarked({ id: 'a1' }, true);
    shown.value = [row('b')];
    shown.value = [row('a', 'a1'), row('b')];
    expect(ids(marks.rows.value)).toEqual(['b']);
  });
});
