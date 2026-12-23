import { MAX_PAGE_SIZE, type Page } from './useListView';

/**
 * API-C-4: all records of a list, page after page, so that none is missing from choices or an order:
 * `loadAllPages((paging) => call(api.listUnits({ query: { ...paging, sort: ['name,asc'] }, signal })))`. A record that
 * moved to the next page meanwhile comes twice and is kept once.
 */
export async function loadAllPages<R extends { id: number }>(
  loadPage: (paging: { page: number; size: number }) => Promise<Page<R>>): Promise<R[]> {
  const records = new Map<number, R>();
  for (let page = 0; ; page += 1) {
    const { content, totalElements } = await loadPage({ page, size: MAX_PAGE_SIZE });
    content.forEach((record) => records.set(record.id, record));
    if (content.length === 0 || (page + 1) * MAX_PAGE_SIZE >= totalElements) {
      return [...records.values()];
    }
  }
}
