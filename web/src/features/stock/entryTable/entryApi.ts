import {
  api, call, isApiError, type StockEntriesPatchResponse, type StockEntriesPreviewResponse, type StockEntryPreviewResponse,
  type StockEntryResponse,
} from '@/api';
import { loadAllPages, type FoundRecords } from '@/shared/list';

/** The resources of W06.6 under the names the page uses. */
export type Entry = StockEntryResponse;
export type SavedEntries = StockEntriesPatchResponse;
export type EntriesPreview = StockEntriesPreviewResponse;
export type EntryPreview = StockEntryPreviewResponse;

/** FM-BK-11, FM-BK-16: the most entries of one save, which is one transaction of the database. */
export const MAX_ENTRIES = 500;
/** Hundreds of entries are checked and booked at once. */
export const SAVE_TIMEOUT_MS = 120_000;
/** Up to this many entries are read one by one, more through the list. */
const SINGLE_READS = 10;
const NOT_FOUND = 404;
/** How many products a search for the filter shows. */
const PRODUCTS_SHOWN = 10;

/** The newest state of entries; `gone`: used up or never there. The API has no way to ask for several by their ids. */
export async function readCurrent(ids: readonly number[]): Promise<{ entries: Entry[]; gone: number[] }> {
  const wanted = new Set(ids);
  const listed = ids.length <= SINGLE_READS ? [] : (await loadAllPages((paging) => call(api.listStockEntries({
    query: { ...paging, sort: ['id,asc'] } })))).filter(({ id }) => wanted.has(id));
  const found = new Set(listed.map(({ id }) => id));
  const rest = await Promise.all(ids.filter((id) => !found.has(id)).map(async (id) => {
    try {
      const entry = await call(api.getStockEntry({ path: { id } }));
      return entry.closedAt === undefined ? entry : id;
    } catch (error) {
      if (isApiError(error) && error.status === NOT_FOUND) {
        return id;
      }
      throw error;
    }
  }));
  return { entries: [...listed, ...rest.filter((entry) => typeof entry !== 'number')],
    gone: rest.filter((entry) => typeof entry === 'number') };
}

export async function findProducts(text: string, signal: AbortSignal): Promise<FoundRecords> {
  const { content, totalElements } = await call(api.listProducts({
    query: { q: text, page: 0, size: PRODUCTS_SHOWN, sort: ['name,asc'] }, signal }));
  return { records: content.map(({ id, name }) => ({ value: String(id), label: name })), total: totalElements };
}

export async function nameOfProduct(id: string, signal: AbortSignal): Promise<string> {
  return (await call(api.getProduct({ path: { id: Number(id) }, signal }))).name;
}
