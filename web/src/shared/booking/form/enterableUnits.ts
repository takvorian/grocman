import { computed, onScopeDispose, ref, shallowReactive, watch } from 'vue';
import { api, call, ErrorCode, isApiError, type ApiError, type StockEntryResponse, type UnitRef } from '@/api';
import type { Reading } from '@/shared/composables/useReading';
import type { Validator } from '@/shared/form';
import { valueAt } from '@/shared/form/paths';
import { textKey } from '@/shared/i18n';
import type { ChosenProduct } from './bookedProduct';

/**
 * A unit in the choice of a field; `notOffered`: it stands in the field, but the server no longer takes it for the
 * product.
 */
export interface UnitChoice extends UnitRef {
  readonly notOffered?: boolean;
}

/** The package an amount is of, as the id of its barcode; `''`: of none. */
export type PackageId = string;

/** The package of an entry; `undefined`: the entry is not known (yet). */
export const packageOfEntry = (entry: StockEntryResponse | undefined): PackageId | undefined =>
  (entry === undefined ? undefined : String(entry.productBarcodeId ?? ''));

export interface EnterableUnitsOptions {
  product: () => ChosenProduct | undefined;
  booking: { readonly form: { readonly values: unknown } };
  /** The fields of units on the page (`lines[0].unit`). */
  fields: () => readonly string[];
  /** `undefined`: it is not known what the amount beside the field is of; nothing is read then. */
  packageOf: (field: string) => PackageId | undefined;
  /** Further units known by name, beside the stock unit: they can be shown before the list is there. */
  named?: () => readonly (UnitRef | undefined)[];
}

export interface EnterableUnits {
  /** For `<ReferenceFailure>`. */
  readonly list: Pick<Reading<unknown>, 'failed' | 'loading' | 'load'>;
  /**
   * What a field offers: the units of the server in its order, and the one in the field even if it is none of them.
   * Until the server has named them, the stock unit, which always can be entered.
   */
  choices(field: string): UnitChoice[];
  /** The server is known to take the unit there. */
  offers(field: string, unitId: string): boolean;
  /** The server is known not to take it: nothing is said while its list is not there. */
  refuses(field: string, unitId: string): boolean;
  /**
   * The units of the field are being read, and nothing is known of them yet: the page says so beside it
   * (`<AmountFields>`).
   */
  isLoading(field: string): boolean;
  /** They could not be read; also while they are read once more. */
  hasFailed(field: string): boolean;
  /**
   * Rule of the field: refuses a unit the server does not name; nothing while its list is not known. A repetition after
   * a lost answer is excepted by `useBookingForm`, as from every rule.
   */
  readonly available: Validator;
  /**
   * The units for a package, read if need be; `undefined`: they could not be read, or the product is another one by
   * now.
   */
  read(of: PackageId): Promise<readonly UnitRef[] | undefined>;
  /** The booking was refused (`refused` of `useBookingForm`): if because of a unit, the lists are read again. */
  refused(error: ApiError): void;
}

const UNIT_FIELD = /(^|\.)unit$/;

/**
 * FM-U-4, FM-U-5, D73 (c): the units an amount of a product can be entered in, exactly as the server names them, read
 * once per product and package. Their order proposes nothing: what a field starts with comes from the preview or the
 * product.
 */
export function useEnterableUnits({ product, booking, fields, packageOf,
  named = () => [] }: EnterableUnitsOptions): EnterableUnits {
  const productId = (): number | undefined => product()?.id;
  const known = (): (UnitRef | undefined)[] => [product()?.stockUnit, ...named()];
  const lists = shallowReactive(new Map<PackageId, readonly UnitRef[]>());
  const failures = shallowReactive(new Set<PackageId>());
  const running = shallowReactive(new Map<PackageId, Promise<readonly UnitRef[] | undefined>>());
  /** Every unit seen for this product: one in a field keeps its name when it is no longer offered. */
  const seen = shallowReactive(new Map<number, UnitRef>());
  let life = new AbortController();
  let about: number | undefined;
  const failed = ref(false);

  /** Drops what was read, and cancels what is being read. */
  function forget(): void {
    life.abort();
    life = new AbortController();
    [lists, failures, running].forEach((kept) => kept.clear());
  }
  onScopeDispose(() => life.abort());

  /** What was read about another product says nothing about this one. */
  function followProduct(): number | undefined {
    const id = productId();
    if (id !== about) {
      about = id;
      forget();
      seen.clear();
    }
    return id;
  }

  async function request(id: number, of: PackageId,
    { signal }: AbortController): Promise<readonly UnitRef[] | undefined> {
    try {
      const units = await call(api.listProductUnits({ path: { productId: id },
        ...(of === '' ? {} : { query: { productBarcodeId: Number(of) } }), signal }));
      if (signal.aborted) {
        return undefined;
      }
      units.forEach((unit) => seen.set(unit.id, unit));
      lists.set(of, units);
      failures.delete(of);
      return units;
    } catch (error) {
      if (!isApiError(error)) {
        throw error;
      }
      if (!signal.aborted && error.code !== ErrorCode.ABORTED) {
        failures.add(of);
      }
      return undefined;
    } finally {
      if (!signal.aborted) {
        running.delete(of);
      }
    }
  }

  function read(of: PackageId): Promise<readonly UnitRef[] | undefined> {
    const id = followProduct();
    const units = lists.get(of);
    if (id === undefined || units !== undefined) {
      return Promise.resolve(units);
    }
    const reading = running.get(of) ?? request(id, of, life);
    running.set(of, reading);
    return reading;
  }

  const inUse = (): PackageId[] => [...new Set(fields().map(packageOf).filter((of) => of !== undefined))];
  const readMissing = (of: readonly PackageId[]): Promise<unknown> => Promise.all(of.map(read));
  watch(() => [productId(), ...inUse()], () => {
    followProduct();
    void readMissing(inUse().filter((of) => !failures.has(of)));
  }, { immediate: true });
  watch(() => inUse().some((of) => failures.has(of)), (is) => {
    failed.value = is;
  }, { immediate: true });
  watch(known, (units) => units.forEach((unit) => {
    if (unit !== undefined && !seen.has(unit.id)) {
      seen.set(unit.id, unit);
    }
  }), { immediate: true, flush: 'sync' });

  function listOf(field: string): readonly UnitRef[] | undefined {
    const of = packageOf(field);
    return of === undefined || about !== productId() ? undefined : lists.get(of);
  }
  function refuses(field: string, unitId: string): boolean {
    const units = listOf(field);
    return units !== undefined && !has(units, unitId);
  }
  const has = (units: readonly UnitRef[], unitId: string): boolean => units.some(({ id }) => String(id) === unitId);
  const nameOf = (unitId: string): UnitRef | undefined => known().find((unit) => String(unit?.id) === unitId)
    ?? seen.get(Number(unitId));

  return {
    list: { failed, loading: computed(() => running.size > 0), load: async () => {
      await readMissing(inUse());
    } },
    choices(field) {
      const [units, value] = [listOf(field), String(valueAt(booking.form.values, field))];
      const stockUnit = product()?.stockUnit;
      const offered = units ?? (stockUnit === undefined ? [] : [stockUnit]);
      const own = value === '' || has(offered, value) ? undefined : nameOf(value);
      return [...offered, ...(own === undefined ? [] : [units === undefined ? own : { ...own, notOffered: true }])];
    },
    offers: (field, unitId) => has(listOf(field) ?? [], unitId),
    refuses,
    isLoading(field) {
      const of = packageOf(field);
      return productId() !== undefined && of !== undefined && listOf(field) === undefined && !failures.has(of);
    },
    hasFailed: (field) => failures.has(packageOf(field) ?? '') && listOf(field) === undefined,
    available(value, { path = '' }) {
      return value === '' || !refuses(path, String(value)) ? undefined
        : { code: 'CONVERSION_NOT_FOUND', key: textKey('web.booking.amount.unitNotOffered') };
    },
    read,
    refused(error) {
      if (error.fieldErrors.some(({ field }) => UNIT_FIELD.test(field))) {
        forget();
        void readMissing(inUse());
      }
    },
  };
}

/** The units for a booking about one entry: the package of the entry counts. */
export const useUnitsOfEntry = ({ entry, ...options }: Omit<EnterableUnitsOptions, 'packageOf' | 'named'> & {
  entry: () => StockEntryResponse | undefined;
}): EnterableUnits => useEnterableUnits({ ...options, packageOf: () => packageOfEntry(entry()) });
