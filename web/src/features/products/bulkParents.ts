import { computed, type ComputedRef } from 'vue';
import type { GridOption, GridValue } from '@/shared/list/grid';
import type { ReferenceList } from '@/shared/record';
import type { Product } from './productsApi';

/** FM-P-2: one level of parents only, judged with the open changes of all products, as the server judges a save. */
export interface BulkParents {
  /** The product is the parent of others, or becomes it by an open change. */
  hasChildren(product: Product): boolean;
  /** An open change gives the product a parent of its own or deactivates it: it cannot be chosen any more. */
  isRuledOut(id: string): boolean;
  /** Products only an open change makes a possible parent (one that loses its own, one that is activated), by id. */
  readonly added: ComputedRef<ReadonlyMap<string, GridOption>>;
}

interface Changes {
  key: string;
  childrenMore: ReadonlyMap<string, number>;
  ruledOut: ReadonlySet<string>;
  added: ReadonlyMap<string, GridOption>;
}

type Entered = ReadonlyMap<number, { row: Product; value: GridValue }>;

/** `entered`: the open changes of a column, by product. */
export function useBulkParents(parents: ReferenceList<Product>,
  entered: (column: 'parentProductId' | 'active') => Entered): BulkParents {
  /** The open changes that matter; the same object while they are the same, so that no other change draws all rows. */
  const changes = computed<Changes>((old) => {
    const [parentOf, activeOf] = [entered('parentProductId'), entered('active')];
    const changed = [...new Map([...parentOf, ...activeOf])].flatMap(([id, { row }]) => {
      const saved = { parent: String(row.parentProduct?.id ?? ''), active: row.active };
      const [parent, active] = [parentOf.get(id)?.value, activeOf.get(id)?.value];
      const now = { parent: typeof parent === 'string' ? parent : saved.parent,
        active: typeof active === 'boolean' ? active : saved.active };
      return now.parent === saved.parent && now.active === saved.active ? []
        : [{ id: String(id), name: row.name, saved, now }];
    });
    const key = JSON.stringify(changed);
    if (old?.key === key) {
      return old;
    }
    const childrenMore = new Map<string, number>();
    changed.forEach(({ saved, now }) => {
      childrenMore.set(saved.parent, (childrenMore.get(saved.parent) ?? 0) - 1);
      childrenMore.set(now.parent, (childrenMore.get(now.parent) ?? 0) + 1);
    });
    const possible = ({ parent, active }: { parent: string; active: boolean }): boolean => parent === '' && active;
    return { key, childrenMore,
      ruledOut: new Set(changed.filter(({ now }) => !possible(now)).map(({ id }) => id)),
      added: new Map(changed.filter(({ saved, now }) => possible(now) && !possible(saved))
        .map(({ id, name }) => [id, { value: id, label: name }])) };
  });
  /** Read again after a save, unlike the rows of the page. */
  const savedChildren = computed(() => new Map(parents.records.value?.map(({ id, usage }) => [id, usage.children])));

  return {
    hasChildren: ({ id, usage }) =>
      (savedChildren.value.get(id) ?? usage.children) + (changes.value.childrenMore.get(String(id)) ?? 0) > 0,
    isRuledOut: (id) => changes.value.ruledOut.has(id),
    added: computed(() => changes.value.added),
  };
}
