import { useText } from '@/shared/i18n';
import type { FilterDefinitions } from '../filters';
import { inputText } from './cellText';
import type { GridColumn } from './columns';
import type { EditableTable } from './editableTable';
import type { RowState } from './edits';

/** W06.4: what is to say of input that a value of someone else rules out: what was entered, and whose value it is. */
export function useLostInputText<Row, F extends FilterDefinitions, S extends string>(
  grid: () => EditableTable<Row, F, S>): (state: RowState<Row>, column: GridColumn<Row, S>) => string[] {
  const { t } = useText();
  return (state, column) => {
    const lost = state.lost.get(column.key);
    if (lost === undefined) {
      return [];
    }
    const { allColumns, language } = grid();
    const text = (of: GridColumn<Row, S>, value: ReturnType<typeof of.read>): string =>
      inputText(of, value, language.value, state.row) || t('web.grid.empty');
    return [t('web.grid.lost', [text(column, lost.value)]), ...allColumns.filter(({ key }) => lost.causes.includes(key))
      .map((cause) => t('web.grid.lostBecause', [t(cause.label), text(cause, cause.read(state.row))]))];
  };
}
