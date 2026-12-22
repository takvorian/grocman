import { compareText, plainDecimal, type Decimal } from '@/shared/format';
import { columnType, type CellValue, type ListColumn } from './columns';
import type { FilterDefinitions, FilterValues } from './filters';
import type { ListQuery, Page } from './useListView';

export interface LocalPageOptions<Row, F extends FilterDefinitions> {
  columns: readonly ListColumn<Row>[];
  /** Whether a row matches the search text (already trimmed, not empty). Default: any column's text contains it. */
  matches?: (row: Row, search: string) => boolean;
  /** Whether a row passes the filters. Default: every row. */
  passes?: (row: Row, filters: FilterValues<F>) => boolean;
}

function compareValues(left: CellValue, right: CellValue, numeric: boolean, locale: string): number {
  if (left === null || left === undefined || left === '') {
    return right === null || right === undefined || right === '' ? 0 : -1;
  }
  if (right === null || right === undefined || right === '') {
    return 1;
  }
  if (numeric) {
    return Number(plainDecimal(left as Decimal)) - Number(plainDecimal(right as Decimal));
  }
  return compareText(locale, String(left), String(right));
}

/** Whether a text contains the search text, ignoring case and accents as the server's name search does (`matches`). */
export function containsText(text: string, search: string): boolean {
  const fold = (value: string) => value.normalize('NFKD').replace(/\p{M}/gu, '').toLowerCase().replaceAll('ß', 'ss');
  return fold(text).includes(fold(search));
}

/**
 * W00.6 for lists the API returns whole (a handful of keys, the languages): searches, filters, sorts and pages them in
 * the browser like the server would, so the same list building block serves both. Use it inside a loader:
 * `load: (query) => loadAll().then((rows) => pageLocally(rows, query, { columns }))`.
 */
export function pageLocally<Row, F extends FilterDefinitions>(rows: readonly Row[], query: ListQuery<F>,
  options: LocalPageOptions<Row, F>, locale = 'en'): Page<Row> {
  const search = query.search.toLocaleLowerCase(locale);
  const matches = options.matches ?? ((row: Row) => options.columns
    .some((column) => String(column.value(row) ?? '').toLocaleLowerCase(locale).includes(search)));
  const filtered = rows.filter((row) => (search === '' || matches(row, query.search))
    && (options.passes?.(row, query.filters) ?? true));
  const [order] = query.sort;
  const [field, direction] = order?.split(',') ?? [];
  // Without a sort the rows keep the server's order (a column without sort field must not match `undefined`).
  const column = field === undefined ? undefined : options.columns.find((candidate) => candidate.sortField === field);
  if (column !== undefined) {
    const numeric = ['number', 'price'].includes(columnType(column));
    const sign = direction === 'desc' ? -1 : 1;
    filtered.sort((left, right) => sign * compareValues(column.value(left), column.value(right), numeric, locale));
  }
  const start = query.page * query.size;
  return { content: filtered.slice(start, start + query.size), page: query.page, size: query.size,
    totalElements: filtered.length };
}
