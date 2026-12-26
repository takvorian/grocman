import { useText } from '@/shared/i18n';
import type { FilterDefinitions } from '../filters';
import { inputText } from './cellText';
import type { GridColumn } from './columns';
import type { EditableTable } from './editableTable';
import type { RowState } from './edits';

/**
 * W06.4: what is to say of input that a value of someone else rules out: what was entered, unless it is still in its
 * cell, and whose value it is. One that a save without an answer had sent may be the user's own: that is said instead.
 */
export function useLostInputText<Row, F extends FilterDefinitions, S extends string>(
  grid: () => EditableTable<Row, F, S>): (state: RowState<Row>, column: GridColumn<Row, S>) => string[] {
  const { t } = useText();
  return (state, column) => {
    const lost = state.lost.get(column.key);
    const causes = lost?.causes ?? state.brokenBy.get(column.key) ?? [];
    const { allColumns, language } = grid();
    const text = (of: GridColumn<Row, S>, value: ReturnType<typeof of.read>): string =>
      inputText(of, value, language.value, state.row) || t('web.grid.empty');
    return [...lost === undefined ? [] : [t('web.grid.lost', [text(column, lost.value)])],
      ...allColumns.filter(({ key }) => causes.includes(key))
        .map((cause) => {
          const args = [t(cause.label), text(cause, cause.read(state.row))];
          return state.mayBeOwn.has(cause.key) ? t('web.grid.lostUnsure', args) : t('web.grid.lostBecause', args);
        })];
  };
}
