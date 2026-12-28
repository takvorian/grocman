import { knownArrangement, type Arrangements } from './arrangement';
import type { ListColumn } from './columns';
import { isEmptyFilterValue, restoreFilterValue, type FilterDefinitions } from './filters';

/** The order of a list: a sort field of the server and the direction. */
export interface SortOrder<S extends string = string> {
  field: S;
  direction: 'asc' | 'desc';
}

/** W06.1: a choice of columns the user has named: the keys of the columns shown. */
export interface ColumnSet {
  name: string;
  columns: readonly string[];
}

/**
 * Q-UX-2: what a list remembers per user (`/me/views/{viewKey}`): sort, page size, column choice, filters and arrangement. The page
 * number and the search text are not remembered: the data behind a page number changes, and a search is a momentary
 * lookup that would hide entries on the next visit without the user noticing.
 */
export interface RememberedView {
  sort?: SortOrder;
  size?: number;
  /** Columns whose visibility differs from the default (`key → visible`): a column added later shows its default. */
  columns: Record<string, boolean>;
  /** Only filters that are set. */
  filters: Record<string, unknown>;
  /** W06.1: the named choices of columns of a list that offers them. */
  columnSets?: readonly ColumnSet[];
  /** W03.2: how the list is arranged, unless as by default. */
  arrangement?: string;
}

/** What a stored state is checked against when it is read back. */
export interface ViewDefinition<Row> {
  columns: readonly ListColumn<Row>[];
  filters: FilterDefinitions;
  pageSizes: readonly number[];
  arrangements?: Arrangements;
}

const SORT = /^([A-Za-z0-9_.]+),(asc|desc)$/;

export function encodeSort(sort: SortOrder): string {
  return `${sort.field},${sort.direction}`;
}

/** The stored form: `{ sort: "name,asc", size: 50, columns: { email: false }, filters: { active: true } }`. */
export function encodeView(view: RememberedView): Record<string, unknown> {
  const content: Record<string, unknown> = {};
  if (view.sort !== undefined) {
    content.sort = encodeSort(view.sort);
  }
  if (view.size !== undefined) {
    content.size = view.size;
  }
  if (Object.keys(view.columns).length > 0) {
    content.columns = view.columns;
  }
  if (Object.keys(view.filters).length > 0) {
    content.filters = view.filters;
  }
  if (view.columnSets !== undefined && view.columnSets.length > 0) {
    content.columnSets = view.columnSets;
  }
  if (view.arrangement !== undefined) {
    content.arrangement = view.arrangement;
  }
  return content;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

function decodeSort<Row>(stored: unknown, columns: readonly ListColumn<Row>[]): SortOrder | undefined {
  const match = typeof stored === 'string' ? SORT.exec(stored) : null;
  const field = match?.[1];
  if (field === undefined || !columns.some((column) => column.sortField === field)) {
    return undefined;
  }
  return { field, direction: match?.[2] === 'desc' ? 'desc' : 'asc' };
}

function decodeColumns<Row>(stored: unknown, columns: readonly ListColumn<Row>[]): Record<string, boolean> {
  if (!isRecord(stored)) {
    return {};
  }
  const hideable = columns.filter((column) => column.hideable !== false);
  return Object.fromEntries(hideable
    .filter((column) => typeof stored[column.key] === 'boolean'
      && stored[column.key] === (column.hiddenByDefault === true))
    .map((column) => [column.key, stored[column.key] as boolean]));
}

/** The filters of a stored state as they are, not judged yet. */
export function storedFilters(content: unknown): Record<string, unknown> {
  return isRecord(content) && isRecord(content.filters) ? content.filters : {};
}

function decodeFilters(stored: unknown, filters: FilterDefinitions): Record<string, unknown> {
  if (!isRecord(stored)) {
    return {};
  }
  return Object.fromEntries(Object.entries(filters).flatMap(([key, filter]) => {
    const value = Object.hasOwn(stored, key) ? restoreFilterValue(filter, stored[key]) : undefined;
    return value === undefined || isEmptyFilterValue(filter, value) ? [] : [[key, value]];
  }));
}

/** A set whose columns are all gone, and one without a name, is dropped; so are the columns a set names in vain. */
function decodeColumnSets<Row>(stored: unknown, columns: readonly ListColumn<Row>[]): ColumnSet[] {
  if (!Array.isArray(stored)) {
    return [];
  }
  return stored.flatMap((entry: unknown): ColumnSet[] => {
    if (!isRecord(entry) || typeof entry.name !== 'string' || entry.name === '' || !Array.isArray(entry.columns)) {
      return [];
    }
    const named = new Set(entry.columns as unknown[]);
    const known = columns.map(({ key }) => key).filter((key) => named.has(key));
    return known.length === 0 ? [] : [{ name: entry.name, columns: known }];
  });
}

/**
 * Reads a stored state back. Q-UX-2: whatever no longer fits the list (an unknown or no longer sortable column, a
 * removed filter, a value of the wrong type, a page size not offered) is dropped piece by piece; the rest applies.
 */
export function decodeView<Row>(content: unknown, definition: ViewDefinition<Row>): RememberedView {
  const stored = isRecord(content) ? content : {};
  const columnSets = decodeColumnSets(stored.columnSets, definition.columns);
  const arrangement = knownArrangement(definition.arrangements, stored.arrangement);
  const size = typeof stored.size === 'number' && definition.pageSizes.includes(stored.size) ? stored.size : undefined;
  return {
    sort: decodeSort(stored.sort, definition.columns),
    size,
    columns: decodeColumns(stored.columns, definition.columns),
    filters: decodeFilters(stored.filters, definition.filters),
    ...(columnSets.length > 0 ? { columnSets } : {}),
    ...(arrangement === undefined ? {} : { arrangement }),
  };
}
