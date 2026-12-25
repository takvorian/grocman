import { onScopeDispose, readonly, shallowRef, watch, type ShallowRef } from 'vue';
import { isApiError } from '@/api';
import type { ValueBlock } from './creationForm';
import type { GivenValues } from './givenValues';
import { loadLatestOfGroup } from './lookupApi';
import type { ProductChoices } from './productChoices';
import { DUE_DAYS, productValues, type ProductForm } from './productForm';
import type { Product } from './productsApi';

const LOCATIONS = ['defaultLocationId', 'consumeLocationId'] as const;
const SHELF_LIFE = ['dueType', 'neverExpires', ...DUE_DAYS.map(({ field }) => field), 'chillMode', 'chillDays'] as const;

/** The shelf life is one block: "never expires" does not go with days somebody entered. */
function shelfLife(latest: Product): ValueBlock {
  const values = productValues(latest);
  return Object.fromEntries(SHELF_LIFE.map((field) => [field, values[field]]));
}

/**
 * W05.2: a new product gets the locations and the shelf life of the product created last in its group, once per group
 * chosen; those of the group before go again. Only a help: when it cannot be read, the fields stay as they are. Returns
 * that product.
 */
export function useGroupDefaults<T extends ProductForm>(given: GivenValues<T, Product>, { lists }: ProductChoices):
  Readonly<ShallowRef<Product | undefined>> {
  const latest = shallowRef<Product>();
  let reading = new AbortController();
  onScopeDispose(() => reading.abort());

  async function read(groupId: number): Promise<void> {
    const current = new AbortController();
    reading = current;
    try {
      const found = await loadLatestOfGroup(groupId, current.signal);
      if (!current.signal.aborted && found !== undefined) {
        latest.value = found;
        given.give('group', [shelfLife(found)]);
      }
    } catch (error) {
      if (!isApiError(error)) {
        throw error;
      }
    }
  }

  watch(() => given.form.values.productGroupId, (groupId) => {
    reading.abort();
    latest.value = undefined;
    given.revoke('group');
    if (groupId !== '') {
      void read(Number(groupId));
    }
  });

  /** A location that is no longer active is no default (FM-P-1): that needs the list of them. */
  let located: Product | undefined;
  watch([latest, lists.locations.records], ([product, locations]) => {
    if (product === undefined || locations === undefined || product === located) {
      return;
    }
    located = product;
    const values = productValues(product);
    given.give('group', LOCATIONS.filter((field) => locations.some(({ id, active }) => active && String(id) === values[field]))
      .map((field) => ({ [field]: values[field] })));
  });
  return readonly(latest) as Readonly<ShallowRef<Product | undefined>>;
}
