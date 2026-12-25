import { computed } from 'vue';
import type { GridValue } from '@/shared/list/grid';
import type { ReferenceList } from '@/shared/record';
import type { Product } from './productsApi';

/** FM-P-2: one level of parents only, judged with the open changes of all products, as the server judges a save. */
export interface BulkParents {
  /** The product is the parent of others, or becomes it by an open change. */
  hasChildren(product: Product): boolean;
  /** An open change gives the product a parent of its own (one that has a parent saved is not in the list of parents). */
  getsParent(id: string): boolean;
}

/** `entered`: the open changes of the column "parent product", by product. */
export function useBulkParents(parents: ReferenceList<Product>,
  entered: () => ReadonlyMap<number, { row: Product; value: GridValue }>): BulkParents {
  /** The open changes that matter; the same object while they are the same, so that no other change draws all rows. */
  const changes = computed<{ key: string; childrenMore: ReadonlyMap<string, number>; withParent: ReadonlySet<string> }>((old) => {
    const moved = [...entered()].flatMap(([id, { row, value }]) => {
      const saved = String(row.parentProduct?.id ?? '');
      return typeof value === 'string' && value !== saved ? [{ id: String(id), saved, value }] : [];
    });
    const key = JSON.stringify(moved);
    if (old?.key === key) {
      return old;
    }
    const childrenMore = new Map<string, number>();
    const count = (parent: string, by: number): Map<string, number> =>
      childrenMore.set(parent, (childrenMore.get(parent) ?? 0) + by);
    moved.forEach(({ saved, value }) => {
      count(saved, -1);
      count(value, 1);
    });
    return { key, childrenMore, withParent: new Set(moved.filter(({ value }) => value !== '').map(({ id }) => id)) };
  });
  /** Read again after a save, unlike the rows of the page. */
  const savedChildren = computed(() => new Map(parents.records.value?.map(({ id, usage }) => [id, usage.children])));

  return {
    hasChildren: ({ id, usage }) =>
      (savedChildren.value.get(id) ?? usage.children) + (changes.value.childrenMore.get(String(id)) ?? 0) > 0,
    getsParent: (id) => changes.value.withParent.has(id),
  };
}
