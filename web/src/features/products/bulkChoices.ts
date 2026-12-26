import { computed } from 'vue';
import type { Ref as RecordRef } from '@/api';
import { useText } from '@/shared/i18n';
import type { GridOption } from '@/shared/list/grid';
import type { BulkParents } from './bulkParents';
import { LIST_OF, SAVED, type ChoiceLists, type ListName } from './productChoices';
import type { Availability, ReferenceField } from './productForm';
import type { Product } from './productsApi';

interface NamedRecord {
  id: number;
  name: string;
  active: boolean;
  abbreviation?: string;
  color?: string;
}

/** W06.1: what the cells of many products choose from, with one list per kind of record for all rows. */
export interface BulkChoices {
  readonly parents: BulkParents;
  /** Active records and the one the product has now; without a product, the active ones. */
  options(field: ReferenceField, product?: Product): readonly GridOption[];
  labelOf(field: ReferenceField, id: string, product?: Product): string;
  tagOptions(product?: Product): readonly GridOption[];
  tagLabel(id: string, product?: Product): string;
  /** The rules of the product's form ask it for one product. */
  availabilityFor(product: Product): Availability;
}

function perList<T>(make: (name: ListName) => T): Record<ListName, T> {
  return { units: make('units'), groups: make('groups'), parents: make('parents'), stores: make('stores'),
    containerTypes: make('containerTypes'), locations: make('locations'), tags: make('tags') };
}

export function useBulkChoices(lists: ChoiceLists, parents: BulkParents): BulkChoices {
  const { t } = useText();

  /** `undefined` until the list is loaded. */
  const byId = perList((name) => computed(() => {
    const records: readonly NamedRecord[] | undefined = lists[name].records.value;
    return records === undefined ? undefined : new Map(records.map((record) => [String(record.id), record]));
  }));

  function labelIn(name: ListName, id: string, saved: readonly RecordRef[]): string {
    const known = byId[name].value;
    const record = known?.get(id);
    if (record !== undefined) {
      return record.active ? record.name : t('web.products.choice.inactive', [record.name]);
    }
    const label = saved.find((ref) => String(ref.id) === id)?.name ?? id;
    return known === undefined ? label : t('web.products.choice.gone', [label]);
  }

  function optionOf({ id, name, active: isActive, abbreviation, color }: NamedRecord): GridOption {
    const inactive = t('web.products.choice.inactive', [name]);
    return { value: String(id), label: isActive ? name : inactive, otherLabels: [isActive ? inactive : name],
      ...(color === undefined ? {} : { color }),
      ...(abbreviation === undefined ? {} : { aliases: [abbreviation] }) };
  }
  /** Made once per list: hundreds of rows share them. */
  const active = perList((name) => computed(() => [...byId[name].value?.values() ?? []]
    .filter((record) => record.active).map(optionOf)));

  /** The active records, and what a product has although it is no longer offered. */
  function offered(name: ListName, saved: readonly RecordRef[]): readonly GridOption[] {
    const kept = saved.filter(({ id }) => byId[name].value?.get(String(id))?.active !== true)
      .map((ref) => {
        const record = byId[name].value?.get(String(ref.id));
        return record === undefined ? { value: String(ref.id), label: labelIn(name, String(ref.id), saved) } : optionOf(record);
      });
    return kept.length === 0 ? active[name].value : [...active[name].value, ...kept];
  }

  function savedIn(field: ReferenceField, product: Product | undefined): readonly RecordRef[] {
    const ref = product === undefined ? undefined : SAVED[field](product);
    return ref === undefined ? [] : [ref];
  }

  /** A record that is inactive may stay, one that was deleted may not; before the list is there the server decides. */
  function isAvailable(name: ListName, id: string, saved: readonly RecordRef[]): boolean {
    const records = byId[name].value;
    const record = records?.get(id);
    return records === undefined || (record !== undefined
      && (record.active || saved.some((ref) => String(ref.id) === id)));
  }

  /** Named as the open changes make them, and still found by what they are called as long as they are inactive. */
  const added = computed(() => new Map([...parents.added.value].map(([id, option]) => [id,
    { ...option, otherLabels: [t('web.products.choice.inactive', [option.label])] }])));

  /** FM-P-2: never the product itself nor one with a parent, as the open changes of all products make them. */
  function parentOptions(product: Product | undefined): readonly GridOption[] {
    const saved = String(product?.parentProduct?.id);
    return [...offered('parents', savedIn('parentProductId', product)).filter(({ value }) => !added.value.has(value)),
      ...added.value.values()]
      .filter(({ value }) => value !== String(product?.id) && (value === saved || !parents.isRuledOut(value)));
  }

  function isParentAvailable(id: string, product: Product): boolean {
    return id === String(product.parentProduct?.id) || parents.added.value.has(id)
      || (!parents.isRuledOut(id) && isAvailable('parents', id, []));
  }

  return {
    parents,
    options: (field, product) => (field === 'parentProductId' ? parentOptions(product)
      : offered(LIST_OF[field], savedIn(field, product))),
    labelOf: (field, id, product) => (field === 'parentProductId' ? parents.added.value.get(id)?.label : undefined)
      ?? labelIn(LIST_OF[field], id, savedIn(field, product)),
    tagOptions: (product) => offered('tags', product?.keys ?? []),
    tagLabel: (id, product) => labelIn('tags', id, product?.keys ?? []),
    availabilityFor: (product) => ({
      isAvailable: (field, id) => (field === 'parentProductId' ? isParentAvailable(id, product)
        : isAvailable(LIST_OF[field], id, savedIn(field, product))),
      areTagsAvailable: (ids) => ids.every((id) => isAvailable('tags', id, product.keys)),
    }),
  };
}
