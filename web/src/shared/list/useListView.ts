import {
  computed, onMounted, onScopeDispose, reactive, readonly, ref, shallowRef, toValue, watch, type ComputedRef,
  type DeepReadonly, type MaybeRefOrGetter, type Ref,
} from 'vue';
import { ErrorCode, isApiError, requestTimeout, type ApiError } from '@/api';
import { developerLog } from '@/shared/composables/developerLog';
import { latestRun } from '@/shared/composables/latestRun';
import { dateIn, installationTimeZone } from '@/shared/format';
import { useText, type TextKey } from '@/shared/i18n';
import type { MenuAction, MenuEntry } from '@/shared/ui';
import { defaultArrangement, knownArrangement, type Arrangements } from './arrangement';
import { columnType, type ListColumn } from './columns';
import { csvCell, csvDialect, csvDocument, CSV_MIME_TYPE, downloadBlob, downloadText, exportFileName } from './csv';
import {
  copyFilterValue, effectiveFilterValue, isChoosable, isEmptyFilterValue, isOffered, restoreFilterValue, settledOptions,
  type ChoiceFilter, type FilterDefinitions, type FilterValues, type MultiChoiceFilter,
} from './filters';
import { comparisonKey } from './comparisonKey';
import { presetOf, type ListPreset, type PresetNames, type PresetSource } from './preset';
import { useRowMarks, type RowMarks } from './rowMarks';
import { createViewMemory, fitsViewMemory } from './viewMemory';
import { decodeView, encodeSort, encodeView, storedFilters, type ColumnSet, type SortOrder } from './viewState';

/** One page of a list as the API answers it (API-C-4). */
export interface Page<Row> {
  content: Row[];
  page: number;
  size: number;
  totalElements: number;
}

/** What a list asks its loader for: map it to the endpoint's query parameters (`pageParams` for the paging part). */
export interface ListQuery<F extends FilterDefinitions, C = unknown> {
  page: number;
  size: number;
  /** `field,asc|desc`, as `sort` of the API; empty = the server's order. */
  sort: string[];
  /** The search text, trimmed; `''` = no search. */
  search: string;
  filters: FilterValues<F>;
  /** What the page's `context` returned (a parent record, a tab): not a filter, never remembered. */
  context: C;
  /** The request fetches a page of the CSV export (pass `listHeaders(query)` as the call's headers). */
  exporting: boolean;
  /** The chosen one of the list's `arrangements`. */
  arrangement?: string;
}

/** Loads one page; pass `signal` to the API call so that an outdated request is cancelled. */
export type ListLoader<Row, F extends FilterDefinitions, C = unknown> = (query: ListQuery<F, C>,
  signal: AbortSignal) => Promise<Page<Row>>;

export interface ListViewOptions<Row, F extends FilterDefinitions, S extends string = string, C = unknown> {
  /** `<feature>.<list>`, constant per list (CLAUDE.md): the key of the remembered state. */
  viewKey: string;
  /** The list's title: caption of the table, name of the CSV file. */
  title: TextKey;
  /**
   * The columns in their order; a ref or getter for columns known only at run time (custom fields): a remembered
   * choice of a column that is gone is dropped, a sort by it falls back to `defaultSort`.
   */
  columns: MaybeRefOrGetter<readonly ListColumn<Row, S>[]>;
  /** Loads one page (a method, so that a list with a context still fits the parts that do not know it). */
  load(query: ListQuery<F, C>, signal: AbortSignal): Promise<Page<Row>>;
  /**
   * Parameters outside the filters (the record a sub-list belongs to, a tab): read reactively; a change goes back to
   * page 1 and loads again. Never remembered.
   */
  context?(): C;
  /**
   * The actions of a row (edit, delete, …): a last column with a menu button per row, never hidden, never exported.
   * Entries as for `UiMenuButton`; an empty list shows no button in that row.
   */
  rowActions?(row: Row): readonly MenuEntry[];
  /**
   * W03.3: the most frequent actions of a row as buttons with a symbol before its menu; the label is the accessible name
   * (with the name of the row) and the tooltip, so every action needs its `icon`. Shown and hidden with `rowActions`.
   */
  rowButtons?(row: Row): readonly MenuAction[];
  /**
   * W03.2: the rows below a row (the entries of a product), which unfold with a button in front of it. They are rows like the
   * others, with the same columns, slots and actions and a `rowKey` of their own, but are not counted, sorted or exported: the
   * server delivers them with their row and in its order. An empty list: nothing unfolds.
   */
  subRows?(row: Row): readonly Row[];
  /**
   * W21.3: the rows below a row where the server does not deliver them with it: they are read when the row unfolds, and
   * again when the list has read again. Like `subRows` otherwise; a list has one of the two.
   */
  subRowsOnDemand?: SubRowsOnDemand<Row>;
  /** W03.4, W03.8: whether rows can be marked (`marks` of the list; slot `marks` of `<DataTable>`); read reactively. */
  canMark?(): boolean;
  /** W03.2: ways to arrange the list; `load` gets the chosen one as `query.arrangement`, and it is remembered. */
  arrangements?: Arrangements;
  /**
   * Whether the column of `rowActions` is there (default: yes); read reactively, so that it comes and goes with a
   * permission gained or lost while the page is open.
   */
  showRowActions?(): boolean;
  /** Blocks the menus of `rowActions` visibly while a change of the records runs (`RecordActions.busy`). */
  rowActionsDisabled?(): boolean;
  /**
   * The name of a row for its action menu ("Actions for <name>"), when the first column alone does not name it (the
   * two sides of a conversion). Default: the text of the first column.
   */
  rowName?(row: Row): string;
  /** The row whose record the page shows beside the list: it is highlighted; read reactively. */
  isSelected?(row: Row): boolean;
  /** For a list that shares the width with a panel beside it: narrower cells, column heads wrap. Default: `false`. */
  compact?: boolean;
  /** A stable key of a row (its id). */
  rowKey: (row: Row) => string | number;
  /** The order before the user chooses one; its field is the `sortField` of a column (checked by type). */
  defaultSort?: SortOrder<NoInfer<S>>;
  filters?: F;
  /**
   * Whether the filters are remembered (default: yes). Not for a table that stands for something else on its page, or
   * the next record would open with a part of it (the prices of a product).
   */
  rememberFilters?: boolean;
  /**
   * W21.1: the file of an endpoint that exports the list by itself, for the filters and the order of `query` (its paging says
   * nothing), in place of the export made of the rows of the table. A refusal of the server (4xx) is shown with its own text.
   */
  exportFile?(query: ListQuery<F, C>, signal: AbortSignal): Promise<Blob>;
  /** The label of the search field; without it the list has no search. */
  search?: TextKey;
  /**
   * W02.1: filters another page asks for in the address (`() => route.query`; `presetOf` says how they are written), read
   * reactively. While the address has any, they are there in place of the remembered ones and the user can change them like
   * those, but nothing about filters is remembered: the user's own come back with the address without them
   * (`presetActive`: the page says so and leads there). Sort, columns, page size and arrangement are remembered as ever.
   * `'unfiltered'`: the address asks for something that is no filter, and the user's own do not apply either.
   */
  preset?(): PresetSource;
  /** What the address calls filters whose keys are others (`{ product: 'productId' }`); their keys then say nothing there. */
  presetNames?: PresetNames<NoInfer<F>>;
  /** Page sizes offered; the first is the default. */
  pageSizes?: readonly number[];
}

export interface SubRowsOnDemand<Row> {
  /** Whether something unfolds below the row. */
  has(row: Row): boolean;
  /** Reads those rows, with a `rowKey` of their own; pass `signal` to the API call. */
  load(row: Row, signal: AbortSignal): Promise<readonly Row[]>;
  /** What the button in front of the row says; default: "Entries of <name of the row>". */
  label?(row: Row): string;
}

export type ListStatus = 'starting' | 'ready' | 'error';
/**
 * `incomplete`: the file was offered, but the list changed while it was fetched (rows missing or the total moved);
 * `refused`: the server does not make its file (`exportFile`) and says why.
 */
export type ExportStatus = 'idle' | 'running' | 'tooMany' | 'failed' | 'incomplete' | 'refused';

export interface ListExport {
  status: ExportStatus;
  fetched: number;
  total: number;
  /** The server's reason for `refused`, in the language of the page when the export started (Q-I18N-3). */
  refusal?: { text: string; language: string } | undefined;
}

export interface ListView<Row, F extends FilterDefinitions, S extends string = string, C = unknown> {
  readonly options: Readonly<ListViewOptions<Row, F, S, C>>;
  readonly rows: Readonly<Ref<readonly Row[]>>;
  readonly total: Readonly<Ref<number>>;
  readonly page: Readonly<Ref<number>>;
  readonly size: Readonly<Ref<number>>;
  readonly pageCount: ComputedRef<number>;
  readonly pageSizes: readonly number[];
  readonly sort: Readonly<Ref<SortOrder<S> | undefined>>;
  readonly search: Readonly<Ref<string>>;
  readonly filters: DeepReadonly<FilterValues<F>>;
  /** A filter or the search is set: an empty result is "no match", not "no entries". */
  readonly narrowed: ComputedRef<boolean>;
  readonly filtersSet: ComputedRef<boolean>;
  /** The filters come from the address (`preset`). */
  readonly presetActive: Readonly<Ref<boolean>>;
  readonly status: Readonly<Ref<ListStatus>>;
  /**
   * The server refused the request (4xx): its `detail`, shown instead of the general failure text; `undefined` while
   * the page is in another language than the detail (Q-I18N-3).
   */
  readonly failure: Readonly<Ref<string | undefined>>;
  /** A request is running (the rows shown may be those of the previous state until it answers). */
  readonly loading: Readonly<Ref<boolean>>;
  /** Every column the list has now, in order. */
  readonly columns: ComputedRef<readonly ListColumn<Row, S>[]>;
  readonly visibleColumns: ComputedRef<readonly ListColumn<Row, S>[]>;
  readonly exporting: DeepReadonly<ListExport>;
  readonly marks: RowMarks<Row>;
  /** The chosen one of `arrangements`; `undefined` for a list without. */
  readonly arrangement: Readonly<Ref<string | undefined>>;
  setArrangement(value: string): void;
  /** The remembered state could not be saved (reported once; the list works on). */
  readonly rememberFailed: Readonly<Ref<boolean>>;
  dismissRememberFailure(): void;
  isVisible(key: string): boolean;
  setVisible(key: string, visible: boolean): void;
  /** Shows exactly these columns and those that cannot be hidden (W06.1). */
  showColumns(keys: readonly string[]): void;
  /** W06.1: the choices of columns the user has named, remembered with the list (`<ColumnSets>`). */
  readonly columnSets: Readonly<Ref<readonly ColumnSet[]>>;
  /**
   * Remembers the columns shown now under a name; a set of the same name is replaced. `false`: the remembered state
   * would be larger than the server stores, nothing was changed.
   */
  saveColumnSet(name: string): boolean;
  removeColumnSet(name: string): void;
  sortBy(field: S): void;
  setPage(page: number): void;
  setSize(size: number): void;
  setSearch(text: string): void;
  setFilter<K extends keyof F & string>(key: K, value: FilterValues<F>[K]): void;
  resetFilters(): void;
  /** How often the filters were reset or came anew from the address: a control with text of its own (a record filter) then starts anew. */
  readonly filterResets: Readonly<Ref<number>>;
  /**
   * Loads the current page again (after a change elsewhere), or the first page with `toFirstPage` (after creating).
   * Done when the list shows the current rows, also when a later load overtook this one.
   */
  reload(options?: { toFirstPage?: boolean }): Promise<void>;
  /**
   * W00.6: downloads every row matching the state at the start (at most {@link EXPORT_ROW_LIMIT}, else a message
   * asks to narrow the filters), fetched {@link MAX_PAGE_SIZE} per request with progress and cancel; visible columns
   * in their order, header from the column texts, file `<list title>-<YYYY-MM-DD>.csv`, format in `csv.ts`. A row
   * that moved between two pages is written once; a list that changed meanwhile is reported as incomplete. With
   * `exportFile` the file is the server's.
   */
  exportCsv(): Promise<void>;
  /** Cancels a running export, or closes its message. */
  cancelExport(): void;
}

/** API-C-4: the default page sizes; the API takes at most 500. */
export const DEFAULT_PAGE_SIZES = [25, 50, 100] as const;
/** API-C-4: the largest page the API returns; the export fetches pages of this size. */
export const MAX_PAGE_SIZE = 500;
/** W00.6: the most rows one export fetches (20 requests); more ask the user to narrow the filters. */
export const EXPORT_ROW_LIMIT = 10_000;
/** Pause in typing before a search or text filter is sent. */
export const SEARCH_DELAY_MS = 300;
/** Q-UX-2: how long the first load waits for the remembered view; a view arriving later is ignored for this visit. */
export const VIEW_WAIT_MS = 3000;
/** Pause after the last change before the remembered state is saved. */
export const SAVE_DELAY_MS = 1000;

/** W00.6: an export page (500 rows) may take longer than an ordinary request. */
export const EXPORT_REQUEST_TIMEOUT_MS = 120_000;

/** The headers of a list request: export pages get {@link EXPORT_REQUEST_TIMEOUT_MS} (`headers: listHeaders(query)`). */
export function listHeaders(query: ListQuery<FilterDefinitions, unknown>): Record<string, string> {
  return query.exporting ? requestTimeout(EXPORT_REQUEST_TIMEOUT_MS) : {};
}

/** The paging part of the query parameters of a list endpoint: `query: { ...pageParams(query), q: query.search }`. */
export function pageParams(query: ListQuery<FilterDefinitions, unknown>): { page: number; size: number; sort: string[] } {
  return { page: query.page, size: query.size, sort: query.sort };
}

/** The server refused the request itself (4xx with a problem), as opposed to an outage or the session ending. */
function isRefused(error: ApiError): boolean {
  const SESSION = [ErrorCode.UNAUTHENTICATED, ErrorCode.PASSWORD_CHANGE_REQUIRED, ErrorCode.FORBIDDEN];
  return error.status >= CLIENT_ERROR_MIN && error.status <= CLIENT_ERROR_MAX && error.detail !== ''
    && !SESSION.some((code) => error.code === code);
}

const CLIENT_ERROR_MIN = 400;
const BAD_REQUEST = 400;
const CLIENT_ERROR_MAX = 499;

function emptyFilters<F extends FilterDefinitions>(filters: F): FilterValues<F> {
  return Object.fromEntries(Object.entries(filters).map(([key, filter]) => [key, copyFilterValue(filter.empty)])) as
    FilterValues<F>;
}

/**
 * W00.6, Q-UX-2: the state of a list – paging, sorting, search, filters, column choice, loading, remembered state and
 * CSV export – for `<DataTable :list="…">`. Call it in the setup of the page; it restores the remembered state and
 * loads the first page when the page is mounted. Changes are made through the methods, never by writing the state.
 */
export function useListView<Row, F extends FilterDefinitions = Record<string, never>, S extends string = string,
  C = unknown>(options: ListViewOptions<Row, F, S, C>): ListView<Row, F, S, C> {
  const { t, locale } = useText();
  const definitions = (options.filters ?? {}) as F;
  const pageSizes = options.pageSizes ?? DEFAULT_PAGE_SIZES;

  const rows = shallowRef<readonly Row[]>([]);
  const total = ref(0);
  const page = ref(0);
  const size = ref(pageSizes[0] ?? DEFAULT_PAGE_SIZES[0]);
  const sort = ref<SortOrder<S> | undefined>(options.defaultSort) as Ref<SortOrder<S> | undefined>;
  const search = ref('');
  const filters = reactive(emptyFilters(definitions)) as FilterValues<F>;
  const columnChoice = ref<Record<string, boolean>>({});
  const columnSets = shallowRef<readonly ColumnSet[]>([]);
  const arrangement = ref(defaultArrangement(options.arrangements));
  const status = ref<ListStatus>('starting');
  /** Rows the table does not show (a failed load keeps them) can be used for nothing. */
  const marks = useRowMarks(computed(() => (status.value === 'ready' ? rows.value : [])), options);
  /** The server's reason and its language, the page's when the request was sent (Q-I18N-3). */
  const failure = shallowRef<{ detail: string; language: string }>();
  /** The state shown comes from the remembered view and the user has not changed it yet. */
  let fromMemory = false;
  /**
   * Q-UX-2: until the remembered view has answered, nothing is loaded (one first load, not two), and what the user
   * changes meanwhile is kept: `touched` names those parts (`sort`, `size`, `filter:<key>`, `column:<key>`).
   */
  let restoring = true;
  const touched = new Set<string>();
  /** The user's own filters, as they are remembered, while the list shows those of a preset. */
  let ownFilters: Record<string, unknown> = {};
  const presetActive = ref(false);
  const loading = ref(false);
  const exporting = reactive<ListExport>({ status: 'idle', fetched: 0, total: 0 });
  const rememberFailed = ref(false);

  const memory = createViewMemory(options.viewKey, {
    delayMs: SAVE_DELAY_MS,
    onFailure: () => {
      rememberFailed.value = true;
    },
  });

  const allColumns = computed(() => toValue(options.columns));
  const filtersSet = computed(() => Object.entries(definitions)
    .some(([key, filter]) => isOffered(filter) && !isEmptyFilterValue(filter, filters[key])));
  const narrowed = computed(() => filtersSet.value || search.value.trim() !== '');
  const pageCount = computed(() => Math.max(1, Math.ceil(total.value / size.value)));

  function isVisible(key: string): boolean {
    const column = allColumns.value.find((candidate) => candidate.key === key);
    if (column === undefined) {
      return false;
    }
    return column.hideable === false || (columnChoice.value[key] ?? column.hiddenByDefault !== true);
  }
  const visibleColumns = computed(() => allColumns.value.filter((column) => isVisible(column.key)));

  function query(): ListQuery<F, C> {
    return {
      page: page.value,
      size: size.value,
      sort: sort.value === undefined ? [] : [encodeSort(sort.value)],
      search: search.value.trim(),
      filters: Object.fromEntries(Object.entries(definitions)
        .map(([key, filter]) => [key, copyFilterValue(effectiveFilterValue(filter, filters[key]))])) as FilterValues<F>,
      context: options.context?.() as C,
      exporting: false,
      ...(arrangement.value === undefined ? {} : { arrangement: arrangement.value }),
    };
  }

  // Loading: only the answer to the latest request is shown; an outdated request is cancelled, and who waits for it
  // waits for the latest one: `reload()` is done when the list shows the current rows.
  let controller: AbortController | undefined;
  let searchTimer: ReturnType<typeof setTimeout> | undefined;

  const load = latestRun(async (isLatest) => {
    clearTimeout(searchTimer);
    controller?.abort();
    const own = new AbortController();
    controller = own;
    loading.value = true;
    const language = locale.value;
    try {
      const result = await options.load(query(), own.signal);
      if (!isLatest()) {
        return;
      }
      if (result.content.length === 0 && result.totalElements > 0 && page.value > 0) {
        // The page no longer exists (entries were deleted): show the last one.
        page.value = Math.ceil(result.totalElements / size.value) - 1;
        await load();
        return;
      }
      rows.value = result.content;
      total.value = result.totalElements;
      status.value = 'ready';
      failure.value = undefined;
    } catch (error) {
      if (!isLatest() || isApiError(error, ErrorCode.ABORTED)) {
        return;
      }
      if (!isApiError(error)) {
        status.value = 'error';
        throw error;
      }
      await failed(error, language);
    } finally {
      if (isLatest()) {
        loading.value = false;
      }
    }
  });

  /**
   * A refused request (4xx with a problem) shows the server's detail. If it was a 400 and carried a remembered state
   * (a sort field or filter value the server no longer takes), the list falls back to its defaults once, loads them
   * and overwrites the remembered view, so the next visit does not fail again.
   */
  async function failed(error: ApiError, language: string): Promise<void> {
    if (!isRefused(error)) {
      status.value = 'error';
      failure.value = undefined;
      return;
    }
    developerLog(`The list ${options.viewKey} was refused by the server:`, error);
    // Only a 400 says the parameters (sort, filters) were refused; a 404 (the parent record of the context is gone),
    // 403, 409 or 422 says nothing about the remembered view, which therefore stays.
    if (fromMemory && error.status === BAD_REQUEST) {
      fromMemory = false;
      applyDefaults();
      remember();
      await load();
      return;
    }
    status.value = 'error';
    failure.value = { detail: error.detail, language };
  }

  function applyDefaults(): void {
    sort.value = options.defaultSort;
    size.value = pageSizes[0] ?? DEFAULT_PAGE_SIZES[0];
    page.value = 0;
    arrangement.value = defaultArrangement(options.arrangements);
    if (!presetActive.value) { // else the user's own were not part of what was refused
      Object.assign(filters, emptyFilters(definitions));
    }
  }

  /** The filters that are set, as they are sent and remembered. */
  function setFilters(): Record<string, unknown> {
    return Object.fromEntries(Object.entries(definitions)
      .map(([key, filter]) => [key, filter, effectiveFilterValue(filter, filters[key])] as const)
      .filter(([, filter, value]) => !isEmptyFilterValue(filter, value))
      .map(([key, , value]) => [key, value]));
  }

  /** Shows the filters of a preset, or the user's own again. */
  function applyPreset(preset: ListPreset | undefined): void {
    if (preset !== undefined && !presetActive.value) {
      ownFilters = setFilters();
    }
    presetActive.value = preset !== undefined;
    const own = (): [string, unknown][] => Object.entries(ownFilters).flatMap(([key, value]) => {
      const kept = definitions[key] === undefined ? undefined : restoreFilterValue(definitions[key], value);
      return kept === undefined ? [] : [[key, kept]]; // a record chosen before can be gone
    });
    Object.assign(filters, emptyFilters(definitions), preset?.filters ?? Object.fromEntries(own()));
    search.value = preset?.search ?? '';
  }

  function remember(): void {
    memory.save(encoded(columnSets.value));
  }

  function encoded(sets: readonly ColumnSet[]): Record<string, unknown> {
    return encodeView({
      sort: sort.value,
      size: size.value === pageSizes[0] ? undefined : size.value,
      columns: { ...columnChoice.value },
      filters: options.rememberFilters === false ? {} : presetActive.value ? ownFilters : setFilters(),
      columnSets: sets,
      arrangement: arrangement.value === defaultArrangement(options.arrangements) ? undefined : arrangement.value,
    });
  }

  /** A change of what the list shows: back to the first page, load, remember. */
  function changed(delayMs = 0): void {
    fromMemory = false;
    page.value = 0;
    if (restoring) {
      return; // the start loads and remembers once the remembered view is applied
    }
    remember();
    if (delayMs > 0) {
      clearTimeout(searchTimer);
      searchTimer = setTimeout(() => void load(), delayMs);
    } else {
      void load();
    }
  }

  /** The remembered view, or `undefined` when it does not come within {@link VIEW_WAIT_MS}. */
  async function rememberedContent(): Promise<unknown> {
    let timer: ReturnType<typeof setTimeout> | undefined;
    const tooLate = new Promise<undefined>((resolve) => {
      timer = setTimeout(() => resolve(undefined), VIEW_WAIT_MS);
    });
    try {
      return await Promise.race([memory.load(), tooLate]);
    } finally {
      clearTimeout(timer);
    }
  }

  async function start(): Promise<void> {
    const content = await rememberedContent();
    const remembered = decodeView(content, {
      columns: allColumns.value, filters: definitions, pageSizes, arrangements: options.arrangements,
    });
    const untouched = (part: string) => !touched.has(part);
    if (untouched('sort')) {
      sort.value = (remembered.sort as SortOrder<S> | undefined) ?? options.defaultSort;
    }
    if (untouched('size')) {
      size.value = remembered.size ?? size.value;
    }
    if (untouched('arrangement')) {
      arrangement.value = remembered.arrangement ?? arrangement.value;
    }
    const columns = Object.entries(remembered.columns).filter(([key]) => untouched(`column:${key}`));
    columnChoice.value = { ...Object.fromEntries(columns), ...columnChoice.value };
    if (untouched('columnSets')) {
      columnSets.value = remembered.columnSets ?? [];
    }
    const stored = options.rememberFilters === false ? {} : remembered.filters;
    if (presetActive.value) {
      // as they are, also of a filter that is not there now: `applyPreset` judges them when they come back
      ownFilters = options.rememberFilters === false ? {} : storedFilters(content);
    }
    const restored = presetActive.value ? [] : Object.entries(stored).filter(([key]) => untouched(`filter:${key}`));
    for (const [key, value] of restored) {
      (filters as Record<string, unknown>)[key] = value;
    }
    fromMemory = (untouched('sort') && remembered.sort !== undefined)
      || (untouched('size') && remembered.size !== undefined) || restored.length > 0
      || (untouched('arrangement') && remembered.arrangement !== undefined);
    restoring = false;
    if (touched.size > 0) {
      remember();
    }
    await load();
  }

  /**
   * Q-UX-2: a remembered choice is kept while its options are still loading; once they are there, an unknown value is
   * dropped, and the list loads again if that value was sent.
   */
  function dropUnknownChoices(): void {
    const values = filters as Record<string, unknown>;
    const unknown = Object.entries(definitions).filter((entry): entry is [string, ChoiceFilter | MultiChoiceFilter] => {
      const [key, filter] = entry;
      if ((filter.kind !== 'choice' && filter.kind !== 'multiChoice') || !isChoosable(filter)) {
        return false;
      }
      const choices = settledOptions(filter).map((option) => option.value);
      const chosen = filter.kind === 'choice' ? [values[key]].filter((value) => value !== '')
        : values[key] as readonly string[];
      return choices.length > 0 && chosen.some((value) => !choices.includes(value as string));
    });
    if (unknown.length === 0) {
      return;
    }
    unknown.forEach(([key, filter]) => {
      const choices = settledOptions(filter).map((option) => option.value);
      values[key] = filter.kind === 'choice' ? ''
        : choices.filter((value) => (values[key] as readonly string[]).includes(value));
    });
    if (status.value !== 'starting' || loading.value) {
      changed();
    }
  }

  watch(() => Object.values(definitions)
    .map((filter) => (filter.kind === 'choice' || filter.kind === 'multiChoice' ? filter.options() : [])),
  dropUnknownChoices);

  /** Columns known at run time changed: a choice of a column that is gone is dropped, a sort by it falls back. */
  function repairColumns(): void {
    if (restoring) {
      return;
    }
    const hideable = new Set(allColumns.value.filter((column) => column.hideable !== false).map((column) => column.key));
    const kept = Object.entries(columnChoice.value).filter(([key]) => hideable.has(key));
    const sortGone = sort.value !== undefined
      && !allColumns.value.some((column) => column.sortField === sort.value?.field);
    if (kept.length !== Object.keys(columnChoice.value).length) {
      columnChoice.value = Object.fromEntries(kept);
      remember();
    }
    if (sortGone) {
      sort.value = options.defaultSort;
      changed();
    }
  }

  watch(allColumns, repairColumns);
  watch(() => options.context?.(), () => {
    fromMemory = false; // the next refusal concerns the new context, not the remembered view
    page.value = 0;
    if (!restoring) {
      void load();
    }
  }, { deep: true });

  const preset = (): ListPreset | undefined => presetOf(options.preset?.() ?? {}, definitions,
    options.search !== undefined, options.presetNames);
  applyPreset(preset());
  // the address alone counts: choices that arrive later must not bring back what the user has changed meanwhile
  watch(() => JSON.stringify(options.preset?.() ?? {}), () => {
    const next = preset();
    if (next === undefined && !presetActive.value) {
      return;
    }
    applyPreset(next);
    filterResets.value += 1; // what was typed into a control belonged to the filters before
    fromMemory = next === undefined && Object.keys(ownFilters).length > 0;
    page.value = 0;
    if (!restoring) {
      void load();
    }
  });

  onMounted(() => void start());
  onScopeDispose(() => {
    clearTimeout(searchTimer);
    controller?.abort();
    exportController?.abort();
    memory.flush();
  });

  function sortBy(field: S): void {
    touched.add('sort');
    const direction = sort.value?.field === field && sort.value.direction === 'asc' ? 'desc' : 'asc';
    sort.value = { field, direction };
    changed();
  }

  function setArrangement(value: string): void {
    if (value !== arrangement.value && knownArrangement(options.arrangements, value) !== undefined) {
      touched.add('arrangement');
      arrangement.value = value;
      changed();
    }
  }

  function setVisible(key: string, visible: boolean): void {
    const column = allColumns.value.find((candidate) => candidate.key === key);
    if (column === undefined || column.hideable === false) {
      return;
    }
    const others = visibleColumns.value.filter((candidate) => candidate.key !== key);
    if (!visible && others.length === 0) {
      return; // at least one column stays
    }
    const choice = { ...columnChoice.value };
    if (visible === (column.hiddenByDefault !== true)) {
      delete choice[key];
    } else {
      choice[key] = visible;
    }
    columnChoice.value = choice;
    touched.add(`column:${key}`);
    if (!restoring) {
      remember();
    }
  }

  function showColumns(keys: readonly string[]): void {
    const hideable = allColumns.value.filter((column) => column.hideable !== false);
    columnChoice.value = Object.fromEntries(hideable
      .filter((column) => keys.includes(column.key) === (column.hiddenByDefault === true))
      .map((column) => [column.key, keys.includes(column.key)]));
    hideable.forEach(({ key }) => touched.add(`column:${key}`));
    if (!restoring) {
      remember();
    }
  }

  function setColumnSets(sets: readonly ColumnSet[]): void {
    columnSets.value = sets;
    touched.add('columnSets');
    if (!restoring) {
      remember();
    }
  }

  function otherSets(name: string): readonly ColumnSet[] {
    return columnSets.value.filter((set) => comparisonKey(set.name) !== comparisonKey(name));
  }

  function saveColumnSet(name: string): boolean {
    const sets = [...otherSets(name), { name, columns: visibleColumns.value.map(({ key }) => key) }];
    if (!fitsViewMemory(encoded(sets))) {
      return false;
    }
    setColumnSets(sets);
    return true;
  }

  function setFilter<K extends keyof F & string>(key: K, value: FilterValues<F>[K]): void {
    touched.add(`filter:${key}`);
    (filters as Record<string, unknown>)[key] = copyFilterValue(value);
    changed(definitions[key]?.kind === 'text' ? SEARCH_DELAY_MS : 0);
  }

  const filterResets = ref(0);
  function resetFilters(): void {
    filterResets.value += 1;
    Object.keys(definitions).forEach((key) => touched.add(`filter:${key}`));
    Object.assign(filters, emptyFilters(definitions));
    search.value = '';
    changed();
  }

  // Export: every page of the current state, one after the other, cancellable.
  let exportController: AbortController | undefined;

  function cellsOf(row: Row, columns: readonly ListColumn<Row, S>[], dialect: ReturnType<typeof csvDialect>): string[] {
    const context = { dialect, timeZone: installationTimeZone.value, yes: t('web.list.yes'), no: t('web.list.no') };
    return columns.map((column) => {
      const value = column.value(row);
      return value === undefined || value === null ? csvCell('text', column.wordInstead?.(row), context)
        : csvCell(columnType(column), value, context);
    });
  }

  interface Fetched {
    rows: Row[];
    /** `totalElements` of the first and of the last page: different when entries came or went meanwhile. */
    firstTotal: number;
    lastTotal: number;
  }

  /** Every page of one fixed query (taken when the export started, so later changes of the list do not mix in). */
  async function fetchAll(base: ListQuery<F, C>, signal: AbortSignal): Promise<Fetched | undefined> {
    const collected = new Map<string | number, Row>();
    let firstTotal: number | undefined;
    for (let index = 0; ; index += 1) {
      const result = await options.load({ ...base, page: index, size: MAX_PAGE_SIZE, exporting: true }, signal);
      if (result.totalElements > EXPORT_ROW_LIMIT) {
        exporting.total = result.totalElements;
        return undefined;
      }
      firstTotal ??= result.totalElements;
      exporting.total = result.totalElements;
      // Entries that moved to the next page while fetching would come twice: the key keeps one.
      result.content.forEach((row) => collected.set(options.rowKey(row), row));
      exporting.fetched = collected.size;
      if (result.content.length < MAX_PAGE_SIZE || (index + 1) * MAX_PAGE_SIZE >= result.totalElements) {
        return { rows: [...collected.values()], firstTotal, lastTotal: result.totalElements };
      }
    }
  }

  /** W00.6: `<list title>-<YYYY-MM-DD>.csv`, whoever writes the file. */
  const fileName = (): string => exportFileName(t(options.title), dateIn(installationTimeZone.value, new Date()));

  async function exportCsv(): Promise<void> {
    if (exporting.status === 'running') {
      return;
    }
    const own = new AbortController();
    exportController = own;
    const base = query();
    const columns = visibleColumns.value;
    const language = locale.value;
    Object.assign(exporting, { status: 'running', fetched: 0, total: total.value, refusal: undefined });
    try {
      if (options.exportFile !== undefined) {
        const file = await options.exportFile({ ...base, exporting: true }, own.signal);
        if (!own.signal.aborted) {
          downloadBlob(fileName(), file);
          exporting.status = 'idle';
        }
        return;
      }
      const fetched = await fetchAll(base, own.signal);
      if (own.signal.aborted) {
        return;
      }
      if (fetched === undefined) {
        exporting.status = 'tooMany';
        return;
      }
      const dialect = csvDialect(locale.value);
      const text = csvDocument(columns.map((column) => t(column.label, column.labelArgs)),
        fetched.rows.map((row) => cellsOf(row, columns, dialect)), dialect);
      downloadText(fileName(), text, CSV_MIME_TYPE);
      const complete = fetched.rows.length === fetched.lastTotal && fetched.firstTotal === fetched.lastTotal;
      Object.assign(exporting, { status: complete ? 'idle' : 'incomplete', fetched: fetched.rows.length,
        total: fetched.lastTotal });
    } catch (error) {
      if (own.signal.aborted) {
        return;
      }
      if (options.exportFile !== undefined && isApiError(error) && isRefused(error)) {
        Object.assign(exporting, { status: 'refused', refusal: { text: error.fieldErrors[0]?.message ?? error.detail, language } });
        return;
      }
      exporting.status = 'failed';
      if (!isApiError(error)) {
        throw error;
      }
    }
  }

  return {
    options,
    rows: readonly(rows) as Readonly<Ref<readonly Row[]>>,
    total: readonly(total),
    page: readonly(page),
    size: readonly(size),
    pageCount,
    pageSizes,
    sort: readonly(sort) as Readonly<Ref<SortOrder<S> | undefined>>,
    search: readonly(search),
    filters: readonly(filters) as DeepReadonly<FilterValues<F>>,
    narrowed,
    filtersSet,
    presetActive: readonly(presetActive),
    status: readonly(status),
    failure: computed(() => (failure.value?.language === locale.value ? failure.value.detail : undefined)),
    loading: readonly(loading),
    columns: allColumns,
    visibleColumns,
    exporting: readonly(exporting),
    marks,
    arrangement: readonly(arrangement),
    setArrangement,
    rememberFailed: readonly(rememberFailed),
    dismissRememberFailure: () => {
      rememberFailed.value = false;
    },
    isVisible,
    setVisible,
    showColumns,
    columnSets: readonly(columnSets),
    saveColumnSet,
    removeColumnSet: (name) => setColumnSets(otherSets(name)),
    sortBy,
    setPage(next) {
      fromMemory = false;
      page.value = Math.min(Math.max(0, next), pageCount.value - 1);
      if (!restoring) {
        void load();
      }
    },
    setSize(next) {
      if (pageSizes.includes(next)) {
        touched.add('size');
        size.value = next;
        changed();
      }
    },
    setSearch(text) {
      fromMemory = false;
      search.value = text;
      page.value = 0;
      clearTimeout(searchTimer);
      if (!restoring) {
        searchTimer = setTimeout(() => void load(), SEARCH_DELAY_MS);
      }
    },
    setFilter,
    resetFilters,
    filterResets: readonly(filterResets),
    reload(reloadOptions) {
      if (reloadOptions?.toFirstPage === true) {
        page.value = 0;
      }
      return load();
    },
    exportCsv,
    cancelExport() {
      exportController?.abort();
      exporting.status = 'idle';
    },
  };
}
