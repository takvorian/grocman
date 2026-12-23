import { describe, expect, it, vi } from 'vitest';
import { loadAllPages } from './allPages';
import { MAX_PAGE_SIZE } from './useListView';

const records = (from: number, count: number) => Array.from({ length: count }, (_, index) => ({ id: from + index }));

describe('all pages of a list (API-C-4)', () => {
  it('API-C-4: asks page after page until every record is there', async () => {
    const total = 2 * MAX_PAGE_SIZE + 1;
    const loadPage = vi.fn(({ page, size }: { page: number; size: number }) => Promise.resolve({ page, size,
      content: records(page * size, Math.min(size, total - page * size)), totalElements: total }));
    expect(await loadAllPages(loadPage)).toHaveLength(total);
    expect(loadPage.mock.calls.map(([paging]) => paging))
      .toEqual([0, 1, 2].map((page) => ({ page, size: MAX_PAGE_SIZE })));
  });

  it('API-C-4: a record that moved to the next page meanwhile is kept once; an empty page ends it', async () => {
    const pages = [records(0, MAX_PAGE_SIZE), records(MAX_PAGE_SIZE - 1, 2), []];
    const all = await loadAllPages(({ page, size }) => Promise.resolve({ page, size, content: pages[page] ?? [],
      totalElements: 5 * MAX_PAGE_SIZE }));
    expect(all).toHaveLength(MAX_PAGE_SIZE + 1);
  });
});
