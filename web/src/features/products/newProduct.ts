import type { SettingResponse } from '@/api';
import { NEW_PRODUCT, type ProductForm } from './productForm';
import type { ProductChoices } from './productChoices';

/** D36 (a): the settings that hold the id of the stock unit and the default location of a new product, 0 for none. */
const DEFAULT_UNIT = 'stock.defaultUnitId';
const DEFAULT_LOCATION = 'stock.defaultLocationId';

function defaultId(settings: readonly SettingResponse[], key: string,
  records: readonly { id: number; active: boolean }[] | undefined): string {
  const setting = settings.find((entry) => entry.key === key);
  const id = setting?.value ?? setting?.defaultValue;
  return records?.some((record) => record.active && record.id === id) === true ? String(id) : '';
}

/**
 * FM-P-1: an empty product with the stock unit and the location of the settings, as far as settings and records are
 * loaded; a record that is missing or inactive counts as none, as on the server.
 */
export function newProduct(settings: readonly SettingResponse[] | undefined, { lists }: ProductChoices): ProductForm {
  return { ...NEW_PRODUCT,
    stockUnitId: defaultId(settings ?? [], DEFAULT_UNIT, lists.units.records.value),
    defaultLocationId: defaultId(settings ?? [], DEFAULT_LOCATION, lists.locations.records.value) };
}
