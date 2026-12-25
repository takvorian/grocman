import type { IconName } from '@/shared/ui';
import type { ListColumn } from './columns';
import type { SortOrder } from './viewState';

export type AriaSort = 'ascending' | 'descending' | 'none';

/** W00.6: what the head of a column says about the order of the list; `undefined`: the column cannot be sorted. */
export function ariaSort(column: Pick<ListColumn<unknown>, 'sortField'>, sort: SortOrder<string> | undefined):
  AriaSort | undefined {
  if (column.sortField === undefined) {
    return undefined;
  }
  if (sort?.field !== column.sortField) {
    return 'none';
  }
  return sort.direction === 'asc' ? 'ascending' : 'descending';
}

export function sortIcon(state: AriaSort | undefined): IconName {
  return state === 'ascending' ? 'sortAscending' : state === 'descending' ? 'sortDescending' : 'sortable';
}
