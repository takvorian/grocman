import { watch } from 'vue';
import type { SettingResponse } from '@/api';
import type { Form } from '@/shared/form';
import { useReferenceList, type ReferenceList } from '@/shared/record';
import type { ProductChoices } from './productChoices';
import type { ProductForm } from './productForm';
import { loadSettings, type Product } from './productsApi';

/** D36 (a): the settings that hold the id of the stock unit and the default location of a new product, 0 for none. */
const DEFAULT_UNIT = 'stock.defaultUnitId';
const DEFAULT_LOCATION = 'stock.defaultLocationId';

type Choosable = { id: number; active: boolean };

function defaultId(settings: readonly SettingResponse[], key: string, records: readonly Choosable[]): string {
  const setting = settings.find((entry) => entry.key === key);
  const id = setting?.value ?? setting?.defaultValue;
  return records.some((record) => record.active && record.id === id) ? String(id) : '';
}

/**
 * FM-P-1: gives the form of a new product the stock unit and the location of the settings, each once, as soon as the
 * settings and its records are loaded; a field the user has changed by then keeps the input. A record that is missing
 * or inactive counts as none, as on the server. When the records are read again later, a default is a choice like any
 * other: one that became inactive stays and is refused at its field. Returns the settings being loaded, and the values
 * of a new product with the defaults known so far.
 */
export function useProductDefaults<T extends ProductForm>(form: Pick<Form<T, Product>, 'rebase'>,
  { lists }: ProductChoices, initial: T): { settings: ReferenceList<SettingResponse>; values: () => T } {
  const settings = useReferenceList(loadSettings);
  let defaults = initial;

  function applyOnce(field: 'stockUnitId' | 'defaultLocationId', key: string,
    list: Pick<ReferenceList<Choosable>, 'records'>): void {
    const stop = watch([settings.records, list.records], ([loaded, records]) => {
      if (loaded !== undefined && records !== undefined) {
        stop();
        defaults = { ...defaults, [field]: defaultId(loaded, key, records) };
        form.rebase(defaults);
      }
    });
  }
  applyOnce('stockUnitId', DEFAULT_UNIT, lists.units);
  applyOnce('defaultLocationId', DEFAULT_LOCATION, lists.locations);
  return { settings, values: () => defaults };
}
