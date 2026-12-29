import { useRoute } from 'vue-router';
import { api, call } from '@/api';
import { AMOUNT, NOTE_MAX_LENGTH, useStockTexts } from '@/shared/booking/form';
import { calendarDate, decimal, maxLength, type FormRules } from '@/shared/form';
import { fromApiNumber, useFormat } from '@/shared/format';
import { textKey } from '@/shared/i18n';
import {
  booleanFilter, choiceFilter, dateRangeFilter, listHeaders, pageParams, recordFilter, useListView,
} from '@/shared/list';
import { asListColumns, gridColumns } from '@/shared/list/grid';
import { findProducts, nameOfProduct, type Entry } from './entryApi';
import type { EntryChoices } from './entryChoices';

/** The cells that can be edited, named as in the request: the messages of the server land there. */
export const EDITABLE = ['dueDate', 'chillFrom', 'locationId', 'containerTypeId', 'tareWeight', 'note'] as const;
export type EditableField = (typeof EDITABLE)[number];

const TARE = { ...AMOUNT, min: 0 };

/** W06.6: what tells an entry apart, which can only be read, and what the table edits. */
function useEntryColumns({ locations, containerTypes }: EntryChoices) {
  const { single } = useStockTexts();
  const format = useFormat();
  return gridColumns<Entry>()([
    { key: 'product', label: textKey('web.stockEntries.product'), type: 'text', width: 14, readonly: true, hideable: false,
      read: ({ product }) => product.name, sortField: 'product',
      detail: ({ stockAmount, location, state, dueDate }) => [single(stockAmount), location.name, ...(state === undefined ? [] : [state.name]),
        ...(dueDate === undefined ? [] : [format.date(dueDate)])].join(' · ') },
    { key: 'amount', label: textKey('web.stockEntries.amount'), type: 'text', width: 7, readonly: true,
      read: ({ stockAmount }) => single(stockAmount), sortField: 'amount' },
    { key: 'state', label: textKey('web.stockEntries.state'), type: 'text', width: 8, readonly: true,
      read: ({ state }) => state?.name ?? '', sortField: 'state' },
    { key: 'opened', label: textKey('web.stockEntries.opened'), type: 'boolean', width: 6, readonly: true,
      read: ({ opened }) => opened, sortField: 'opened' },
    { key: 'purchasedOn', label: textKey('web.stockEntries.purchasedOn'), type: 'date', width: 8, readonly: true,
      read: ({ purchasedOn }) => purchasedOn ?? '', sortField: 'purchasedOn' },
    { key: 'dueDate', label: textKey('web.stockEntries.dueDate'), type: 'date', width: 8,
      read: ({ dueDate }) => dueDate ?? '', sortField: 'dueDate' },
    { key: 'chillFrom', label: textKey('web.stockEntries.chillFrom'), type: 'date', width: 8,
      read: ({ chillFrom }) => chillFrom ?? '', sortField: 'chillFrom' },
    { key: 'locationId', label: textKey('web.stockEntries.location'), type: 'choice', width: 10,
      read: ({ location }) => String(location.id), sortField: 'location',
      options: (entry) => locations.options(entry?.location), labelOf: (id, entry) => locations.labelOf(id, entry?.location) },
    { key: 'containerTypeId', label: textKey('web.stockEntries.containerType'), type: 'choice', width: 10,
      none: textKey('web.stockEntries.noContainerType'),
      read: ({ containerType }) => (containerType === undefined ? '' : String(containerType.id)), sortField: 'containerType',
      options: (entry) => containerTypes.options(entry?.containerType),
      labelOf: (id, entry) => containerTypes.labelOf(id, entry?.containerType) },
    { key: 'tareWeight', label: textKey('web.stockEntries.tareWeight'), type: 'decimal', fractionDigits: AMOUNT.fractionDigits, width: 7,
      read: ({ tareWeight }) => fromApiNumber(tareWeight), sortField: 'tareWeight' },
    { key: 'note', label: textKey('web.stockEntries.note'), type: 'text', multiline: true, width: 14, read: ({ note }) => note ?? '' },
  ]);
}

/** What the contract refuses of a single value. */
export const entryRules = ({ locations, containerTypes }: EntryChoices) => ({ location, containerType }: Entry): FormRules => ({
  dueDate: [calendarDate()], chillFrom: [calendarDate()],
  locationId: [locations.available(location)], containerTypeId: [containerTypes.available(containerType)],
  tareWeight: [decimal(TARE)], note: [maxLength(NOTE_MAX_LENGTH)],
});

/** W06.1: the sets of columns; the first is what the table shows until the user chooses. */
export const COLUMN_SETS = [
  { key: 'all', label: textKey('web.products.bulk.set.all'),
    columns: ['amount', 'state', 'opened', 'purchasedOn', ...EDITABLE] },
  { key: 'dates', label: textKey('web.stockEntries.set.dates'), columns: ['amount', 'state', 'opened', 'purchasedOn', 'dueDate', 'chillFrom', 'locationId'] },
  { key: 'containers', label: textKey('web.stockEntries.set.containers'), columns: ['amount', 'locationId', 'containerTypeId', 'tareWeight', 'note'] },
] as const;

/** More rows on a page than in an ordinary list: one works through them. */
const PAGE_SIZES = [50, 100, 250, 500];

const idOf = (value: string): number | undefined => (value === '' ? undefined : Number(value));

/**
 * W06.6: the open entries, with the filters and the order of `GET /stock-entries`. An address names the filters by their keys
 * (`/stock/entries?location=1&state=2`): so the stock page hands over those both pages know.
 */
export function useEntryList(choices: EntryChoices) {
  const route = useRoute();
  const columns = useEntryColumns(choices);
  const { locations, containerTypes, states } = choices;
  const list = useListView({
    viewKey: 'stock.entryTable',
    title: textKey('web.stockEntries.title'),
    columns: asListColumns(columns),
    rowKey: ({ id }) => id,
    defaultSort: { field: 'dueDate', direction: 'asc' },
    pageSizes: PAGE_SIZES,
    filters: {
      product: recordFilter(textKey('web.stockEntries.product'), { search: findProducts, nameOf: nameOfProduct }),
      location: { ...choiceFilter(textKey('web.stockEntries.location'), locations.filter), complete: () => locations.list.records.value !== undefined },
      state: { ...choiceFilter(textKey('web.stockEntries.state'), states.filter), complete: () => states.list.records.value !== undefined },
      containerType: { ...choiceFilter(textKey('web.stockEntries.containerType'), containerTypes.filter),
        complete: () => containerTypes.list.records.value !== undefined },
      opened: booleanFilter(textKey('web.stockEntries.opened'), { yes: textKey('web.list.yes'), no: textKey('web.list.no') }),
      due: dateRangeFilter(textKey('web.stockEntries.dueDate')),
    },
    preset: () => route.query,
    load: (query, signal) => {
      const { product, location, state, containerType, opened, due } = query.filters;
      return call(api.listStockEntries({ query: { ...pageParams(query), productId: idOf(product), locationId: idOf(location),
        stateId: idOf(state), containerTypeId: idOf(containerType), opened: opened ?? undefined,
        dueFrom: due.from || undefined, dueTo: due.to || undefined }, signal, headers: listHeaders(query) }));
    },
  });
  return { columns, list };
}
