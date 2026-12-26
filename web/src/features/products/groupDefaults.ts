import { onScopeDispose, readonly, shallowRef, watch, type ShallowRef } from 'vue';
import { isApiError } from '@/api';
import type { ValueBlock } from './creationForm';
import type { GivenValues, TakenBack } from './givenValues';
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

/** What a chosen group has done to the form. */
export interface GroupState {
  readonly groupId: string;
  readonly latest: Product | undefined;
  /** Its locations have been given, or found to be no default. */
  readonly isLocated: boolean;
  /** Its last product was still being read. */
  readonly isReading: boolean;
  readonly values: readonly TakenBack[];
}

export interface GroupDefaults {
  /** The product the defaults are from. */
  readonly latest: Readonly<ShallowRef<Product | undefined>>;
  /** Takes the defaults away before the group itself goes. */
  takeAway(): GroupState;
  /** The group is back as it was: its defaults too, but none is given a second time. */
  restore(state: GroupState): void;
}

/**
 * W05.2: a new product gets the locations and the shelf life of the product created last in its group, once per group
 * chosen; those of the group before go again. Only a help: when it cannot be read, the fields stay as they are.
 */
export function useGroupDefaults<T extends ProductForm>(given: GivenValues<T, Product>, { lists }: ProductChoices):
  GroupDefaults {
  /** The group whose defaults the form has got, or is getting. */
  let handled = '';
  let isReading = false;
  /** The product whose locations have been given. */
  let located: Product | undefined;
  const latest = shallowRef<Product>();
  let reading = new AbortController();
  onScopeDispose(() => reading.abort());

  async function read(groupId: number): Promise<void> {
    const current = new AbortController();
    reading = current;
    isReading = true;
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
    } finally {
      if (reading === current) {
        isReading = false;
      }
    }
  }

  function takeAway(): GroupState {
    const state = { groupId: handled, latest: latest.value, isLocated: latest.value !== undefined && located === latest.value,
      isReading, values: given.revoke('group') };
    reading.abort();
    isReading = false;
    handled = '';
    latest.value = undefined;
    return state;
  }

  function choose(groupId: string): void {
    handled = groupId;
    if (groupId !== '') {
      void read(Number(groupId));
    }
  }

  watch(() => given.form.values.productGroupId, (groupId) => {
    if (groupId !== handled) { // else it is back as it was
      takeAway();
      choose(groupId);
    }
  });

  /** A location that is no longer active is no default (FM-P-1): that needs the list of them. */
  watch([latest, lists.locations.records], ([product, locations]) => {
    if (product === undefined || locations === undefined || product === located) {
      return;
    }
    located = product;
    const values = productValues(product);
    given.give('group', LOCATIONS.filter((field) => locations.some(({ id, active }) => active && String(id) === values[field]))
      .map((field) => ({ [field]: values[field] })));
  });
  return {
    latest: readonly(latest) as GroupDefaults['latest'],
    takeAway,
    restore(state) {
      if (state.groupId === '' || state.groupId === handled || state.groupId !== given.form.values.productGroupId) {
        return;
      }
      if (state.isReading) {
        choose(state.groupId);
        return;
      }
      handled = state.groupId;
      located = state.isLocated ? state.latest : undefined;
      latest.value = state.latest;
      given.restore(state.values);
    },
  };
}
