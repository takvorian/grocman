import { computed, watch, type ComputedRef } from 'vue';
import { isApiError, type KeyResponse, type Ref as RecordRef } from '@/api';
import type { Form } from '@/shared/form';
import { useOfferedRecords, useReferenceList, type OfferedRecord, type ReferenceList } from '@/shared/record';
import type { ChoiceOption } from '@/shared/ui';
import { loadAllUnits } from '@/shared/units';
import { REFERENCE_FIELDS, type Availability, type ProductForm, type ReferenceField } from './productForm';
import { stockListOf } from './initialStock';
import {
  loadContainerTypes, loadLocations, loadParentProducts, loadProductGroups, loadStores, loadTags, type Product,
} from './productsApi';
import { isRefused, useOfferedLabel } from './recordChoice';

/** The records a product refers to, each read once for all fields that name them. */
export interface ChoiceLists {
  units: ReferenceList<Awaited<ReturnType<typeof loadAllUnits>>[number]>;
  groups: ReferenceList<Awaited<ReturnType<typeof loadProductGroups>>[number]>;
  parents: ReferenceList<Product>;
  containerTypes: ReferenceList<Awaited<ReturnType<typeof loadContainerTypes>>[number]>;
  locations: ReferenceList<Awaited<ReturnType<typeof loadLocations>>[number]>;
  stores: ReferenceList<Awaited<ReturnType<typeof loadStores>>[number]>;
  tags: ReferenceList<KeyResponse>;
}
export type ListName = keyof ChoiceLists;

/** The list a field chooses from. */
export const LIST_OF: Readonly<Record<ReferenceField, Exclude<ListName, 'tags'>>> = {
  productGroupId: 'groups', parentProductId: 'parents', stockUnitId: 'units', purchaseUnitId: 'units',
  consumeUnitId: 'units', defaultStoreId: 'stores', defaultContainerTypeId: 'containerTypes',
  defaultLocationId: 'locations', consumeLocationId: 'locations', 'nutrition.refUnitId': 'units',
};
const TAGS = /^keyIds(\[\d+\])?$/;

/** The list behind a field the server refuses. */
export function listOf(field: string): ListName | undefined {
  return TAGS.test(field) ? 'tags' : (LIST_OF as Partial<Record<string, ListName>>)[field] ?? stockListOf(field);
}

/** Starts reading every list a product chooses from. */
export function useProductChoiceLists(): ChoiceLists {
  return {
    units: useReferenceList(loadAllUnits), groups: useReferenceList(loadProductGroups),
    parents: useReferenceList(loadParentProducts), containerTypes: useReferenceList(loadContainerTypes),
    locations: useReferenceList(loadLocations), stores: useReferenceList(loadStores), tags: useReferenceList(loadTags),
  };
}

/** The record a product has in a field now. */
export const SAVED: Readonly<Record<ReferenceField, (product: Product) => RecordRef | undefined>> = {
  productGroupId: ({ productGroup }) => productGroup, parentProductId: ({ parentProduct }) => parentProduct,
  stockUnitId: ({ stockUnit }) => stockUnit, purchaseUnitId: ({ purchaseUnit }) => purchaseUnit,
  consumeUnitId: ({ consumeUnit }) => consumeUnit, defaultStoreId: ({ defaultStore }) => defaultStore,
  defaultContainerTypeId: ({ defaultContainerType }) => defaultContainerType,
  defaultLocationId: ({ defaultLocation }) => defaultLocation,
  consumeLocationId: ({ consumeLocation }) => consumeLocation,
  'nutrition.refUnitId': ({ nutrition }) => nutrition?.refUnit,
};

function idIn(form: ProductForm, field: ReferenceField): string {
  return field === 'nutrition.refUnitId' ? form.nutrition.refUnitId : form[field];
}

export interface ProductChoices extends Availability {
  readonly lists: ChoiceLists;
  /** The options of a field; a record that may no longer be chosen says so in its label. */
  options(field: ReferenceField): readonly ChoiceOption[];
  readonly tagOptions: ComputedRef<readonly ChoiceOption[]>;
  /** The abbreviation of the chosen stock unit, in which the amounts of the product are given. */
  readonly stockUnit: ComputedRef<string | undefined>;
  /** A unit by its id, also the one the product has now. */
  unitName(id: string): string;
  /** Runs a save; when the server refuses a record the form names, that list is older than the server's: read again. */
  saving<T>(request: Promise<T>): Promise<T>;
}

/**
 * W04.2: what the choices of a product's form offer: active records, and those the product has now (`saved`;
 * `undefined` for a new one and a copy). One that was chosen and is no longer available stays named and is refused by
 * the rules of the form at once, in place of the server's reason.
 */
export function useProductChoices(form: () => Pick<Form<ProductForm, Product>, 'values' | 'set' | 'touch'>,
  saved: () => Product | undefined): ProductChoices {
  const labelOf = useOfferedLabel();
  const lists = useProductChoiceLists();

  function offeredIn(field: ReferenceField): ComputedRef<OfferedRecord[]> {
    return useOfferedRecords(lists[LIST_OF[field]], () => {
      const product = saved();
      const record = product === undefined ? undefined : SAVED[field](product);
      return record === undefined ? [] : [record];
    }, () => [idIn(form().values, field)].filter((id) => id !== ''));
  }
  const offered = Object.fromEntries(REFERENCE_FIELDS.map((field) => [field, offeredIn(field)])) as
    Record<ReferenceField, ComputedRef<OfferedRecord[]>>;
  const offeredTags = useOfferedRecords(lists.tags, () => saved()?.keys ?? [], () => form().values.keyIds);

  /** A choice that became unavailable says so at once, and no longer when it is available again. */
  function recheck(path: ReferenceField | 'keyIds', chosen: () => readonly string[],
    records: ComputedRef<OfferedRecord[]>): void {
    watch(records, (now) => {
      const ids = chosen();
      if (ids.length === 0) {
        return;
      }
      if (path !== 'keyIds' && ids.some((id) => isRefused(now, id))) {
        form().set(path, ids[0]); // the server's reason goes; that for a tag stands in the message of the form
      }
      form().touch(path);
    });
  }
  REFERENCE_FIELDS.forEach((field) => recheck(field, () => [idIn(form().values, field)].filter((id) => id !== ''),
    offered[field]));
  recheck('keyIds', () => form().values.keyIds, offeredTags);

  const colors = computed(() => new Map([...saved()?.keys ?? [], ...lists.tags.records.value ?? []]
    .map(({ id, color }) => [id, color])));

  return {
    lists,
    options: (field) => offered[field].value
      .filter(({ id }) => field !== 'parentProductId' || id !== saved()?.id) // FM-P-2: never its own parent
      .map((record) => ({ value: String(record.id), label: labelOf(record) })),
    tagOptions: computed(() => offeredTags.value.map((record) => ({ value: String(record.id), label: labelOf(record),
      color: colors.value.get(record.id) }))),
    stockUnit: computed(() => {
      const id = form().values.stockUnitId;
      const product = saved();
      return lists.units.records.value?.find((unit) => String(unit.id) === id)?.abbreviation
        ?? (String(product?.stockUnit.id) === id ? product?.stockUnit.abbreviation : undefined);
    }),
    unitName(id) {
      const own = saved()?.stockUnit;
      return lists.units.records.value?.find((unit) => String(unit.id) === id)?.name
        ?? (String(own?.id) === id ? own?.name : undefined) ?? '';
    },
    isAvailable: (field, id) => !isRefused(offered[field].value, id),
    areTagsAvailable: (ids) => !ids.some((id) => isRefused(offeredTags.value, id)),
    async saving<T>(request: Promise<T>) {
      try {
        return await request;
      } catch (error) {
        if (isApiError(error)) {
          const outdated = new Set(error.fieldErrors.map(({ field }) => listOf(field)).filter((name) => name !== undefined));
          outdated.forEach((name) => void lists[name].refresh());
        }
        throw error;
      }
    },
  };
}
