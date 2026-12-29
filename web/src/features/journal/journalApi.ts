import {
  api, call, type JournalRowResponse, type JournalTotalsResponse, type JournalUserResponse, type KeyResponse,
  type LocationResponse, type StockTransactionResponse,
} from '@/api';
import { loadAllPages, type FoundRecords } from '@/shared/list';

/** The resources of W21 under the names the page uses. */
export type JournalRow = JournalRowResponse;
export type JournalTotals = JournalTotalsResponse;
export type JournalTotal = JournalTotals['receipts'];
export type JournalUser = JournalUserResponse;
export type BookingTypeName = JournalRow['type'];
export type Transaction = StockTransactionResponse;

/** What the filters choose from: every record, active or not, as bookings may still name it. */
export function loadLocations(signal?: AbortSignal): Promise<LocationResponse[]> {
  return loadAllPages((paging) => call(api.listLocations({ query: { ...paging, sort: ['sortOrder,asc'] }, signal })));
}

/** FM-K-1: the keys of every key type for bookings; the API lists the keys of one type. */
export async function loadBookingKeys(signal?: AbortSignal): Promise<KeyResponse[]> {
  const types = await loadAllPages((paging) => call(api.listKeyTypes({ query: { ...paging, usage: 'BOOKING' }, signal })));
  const keys = await Promise.all(types.map(({ id }) =>
    loadAllPages((paging) => call(api.listKeys({ path: { keyTypeId: id }, query: paging, signal })))));
  return keys.flat();
}

export function loadUsers(signal?: AbortSignal): Promise<JournalUser[]> {
  return call(api.listStockJournalUsers({ signal }));
}

/** How many products a search for the filter shows. */
const PRODUCTS_SHOWN = 10;

export async function findProducts(text: string, signal: AbortSignal): Promise<FoundRecords> {
  const { content, totalElements } = await call(api.listProducts({
    query: { q: text, page: 0, size: PRODUCTS_SHOWN, sort: ['name,asc'] }, signal }));
  return { records: content.map(({ id, name }) => ({ value: String(id), label: name })), total: totalElements };
}

export async function nameOfProduct(id: string, signal: AbortSignal): Promise<string> {
  return (await call(api.getProduct({ path: { id: Number(id) }, signal }))).name;
}

export function loadTransaction(id: number, signal: AbortSignal): Promise<Transaction> {
  return call(api.getStockTransaction({ path: { id }, signal }));
}
