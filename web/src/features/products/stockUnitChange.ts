import { computed, onScopeDispose, reactive, shallowRef, watch, type ComputedRef } from 'vue';
import { isApiError } from '@/api';
import { decimal, type Form, type FormRules, type StoredArgument, type ValidationMessage, type Validator } from '@/shared/form';
import { fromApiNumber, toApiNumber } from '@/shared/format';
import { textKey } from '@/shared/i18n';
import { AMOUNT } from './limits';
import type { ProductChoices } from './productChoices';
import {
  CONVERSION_NOT_FOUND, CONVERSION_OUT_OF_RANGE, loadBarcodeConversions, resolveConversion,
} from './productConversionsApi';
import type { ProductForm } from './productForm';
import type { Product } from './productsApi';

/** The amounts of a product that are given in its stock unit. */
export const STOCK_UNIT_AMOUNTS = ['minStockAmount', 'quickConsumeAmount'] as const;
export type StockUnitAmount = (typeof STOCK_UNIT_AMOUNTS)[number];

/** An amount as it was before the unit changed. */
export interface AmountOrigin {
  amount: string;
  unitId: string;
}
/** `leftOut`: the user goes on without it. */
type State = 'converting' | 'converted' | 'missing' | 'outOfRange' | 'failed' | 'leftOut';
type OpenState = Exclude<State, 'converted' | 'leftOut'>;
interface Conversion {
  origin: AmountOrigin;
  state: State;
  /** What this has put into the field; anything else there is the user's. */
  given: string;
}

/** Why an amount is demanded again; `{0}` `{1}` is the amount before with its unit, `{2}` the new unit. */
const OPEN_TEXTS = {
  converting: textKey('web.products.stockUnit.converting'),
  missing: textKey('web.products.stockUnit.missing'),
  outOfRange: textKey('web.products.stockUnit.outOfRange'),
  failed: textKey('web.products.stockUnit.failed'),
} as const satisfies Record<OpenState, unknown>;
const ZERO = 0;
const isAmount = decimal({ ...AMOUNT, min: ZERO });
/** Whether the field takes it; what it refuses stays as it was typed. */
const isConvertible = (amount: string): boolean => amount !== '' && isAmount(amount, { values: {} }) === undefined;

export interface StockUnitChange {
  /** The unit saved and the one chosen in its place, by name; `undefined` while it is not changed. */
  readonly changing: ComputedRef<{ from: string; to: string } | undefined>;
  /** The unit of the packages this has entered as the purchase unit, by name. */
  readonly packageUnit: ComputedRef<string | undefined>;
  /** The unit of the packages would have to stay as the purchase unit, but is inactive and cannot be chosen, by name. */
  readonly inactivePackageUnit: ComputedRef<string | undefined>;
  /** What a field was converted from, while it holds the result. */
  convertedFrom(field: StockUnitAmount): AmountOrigin | undefined;
  /** The amount before could not be converted, and nothing was entered in its place. */
  isOpen(field: StockUnitAmount): boolean;
  /** Goes on without the amount. */
  leaveOut(field: StockUnitAmount): void;
  /** Why the field may not stay empty. */
  problemOf(field: StockUnitAmount, value: unknown): ValidationMessage | undefined;
}

/** The rules of the form, with the reason why an amount is asked for again. */
export function withStockUnitChange(rules: FormRules, change: () => StockUnitChange | undefined): FormRules {
  const settled = (field: StockUnitAmount): Validator => (value) => change()?.problemOf(field, value);
  return { ...rules, ...Object.fromEntries(STOCK_UNIT_AMOUNTS
    .map((field) => [field, [settled(field), ...rules[field] ?? []]])) };
}

/**
 * FM-U-6, W04.2, D68: another stock unit in the form of a saved product. Saving sends both amounts, so a number left as it
 * was would silently mean the new unit. Each is therefore converted by the server at once, visibly; where that is not
 * possible the field is emptied and asks for it, with the amount before. The way back to a unit brings back what was entered
 * in it. Where the barcodes say what a package holds, the unit of the package has to stay (FM-P-4): it is entered as the
 * purchase unit, if there is none, and taken back with the change.
 */
export function useStockUnitChange(form: Form<ProductForm, Product>, saved: () => Product | undefined,
  choices: ProductChoices): StockUnitChange {
  const conversions = reactive<Partial<Record<StockUnitAmount, Conversion>>>({});
  const proposedUnit = shallowRef<string>();
  /** The unit in which the barcodes tell their content, once known. */
  const packageUnitId = shallowRef<string>();
  /** The unit the amounts are in now. */
  let unitId = form.values.stockUnitId;
  let latest = new AbortController();
  onScopeDispose(() => latest.abort());

  const savedUnit = (): string => String(saved()?.stockUnit.id ?? '');
  const isGiven = (field: StockUnitAmount): boolean => conversions[field]?.given === form.values[field];

  function put(field: StockUnitAmount, given: string, state: State, origin: AmountOrigin): void {
    conversions[field] = { origin, state, given };
    form.set(field, given);
    if (state !== 'converting') {
      form.touch(field);
    }
  }

  async function convert(field: StockUnitAmount, origin: AmountOrigin, productId: number, signal: AbortSignal): Promise<void> {
    put(field, '', 'converting', origin);
    const answer = await resolved(origin, productId, signal);
    if (signal.aborted || conversions[field]?.state !== 'converting') {
      return;
    }
    if (isGiven(field)) {
      put(field, answer.amount, answer.state, origin);
    } else {
      delete conversions[field]; // the user was faster
    }
  }

  async function resolved({ amount, unitId: fromUnitId }: AmountOrigin, productId: number, signal: AbortSignal):
    Promise<{ amount: string; state: State }> {
    const number = toApiNumber(amount) ?? ZERO;
    if (number === ZERO) {
      return { amount, state: 'converted' }; // nothing is nothing in every unit
    }
    try {
      const { result } = await resolveConversion({ productId, amount: number, fromUnitId, toUnitId: unitId }, signal);
      return { amount: fromApiNumber(result), state: 'converted' };
    } catch (error) {
      if (!isApiError(error)) {
        throw error;
      }
      return { amount: '', state: isApiError(error, CONVERSION_NOT_FOUND) ? 'missing'
        : isApiError(error, CONVERSION_OUT_OF_RANGE) ? 'outOfRange' : 'failed' };
    }
  }

  /** The form refuses an inactive unit, except where the product has it already. */
  const isInactive = (id: string): boolean => String(saved()?.purchaseUnit?.id) !== id
    && choices.lists.units.records.value?.find((unit) => String(unit.id) === id)?.active === false;

  /** The content of a package without a purchase unit is told in the stock unit of kind PACKAGE (D40). */
  async function keepPackageUnit(product: Product, signal: AbortSignal): Promise<void> {
    const before = String(product.stockUnit.id);
    if (form.values.purchaseUnitId !== '') {
      return;
    }
    let isUnitOfPackages: boolean;
    try {
      isUnitOfPackages = (await loadBarcodeConversions(product.id, signal)).some(({ fromUnit }) => String(fromUnit.id) === before);
    } catch (error) {
      if (!isApiError(error)) {
        throw error;
      }
      return; // the server refuses the change where the unit is missing, and says which
    }
    if (!isUnitOfPackages || signal.aborted) {
      return;
    }
    packageUnitId.value = before;
    if (form.values.purchaseUnitId === '' && !isInactive(before)) {
      proposedUnit.value = before;
      form.set('purchaseUnitId', before);
    }
  }

  function takeBackPackageUnit(): void {
    if (proposedUnit.value !== undefined && form.values.purchaseUnitId === proposedUnit.value
      && form.holdsInput('purchaseUnitId')) { // else it is saved
      form.set('purchaseUnitId', '');
    }
    proposedUnit.value = undefined;
    packageUnitId.value = undefined;
  }

  function changeUnit(product: Product, next: string): void {
    latest.abort();
    latest = new AbortController();
    const { signal } = latest;
    const before = unitId;
    unitId = next;
    for (const field of STOCK_UNIT_AMOUNTS) {
      const known = isGiven(field) ? conversions[field] : undefined;
      const origin = known?.origin ?? { amount: form.values[field], unitId: before };
      if (known?.state === 'leftOut' && origin.unitId !== next) {
        continue;
      }
      delete conversions[field];
      if (origin.unitId === next) {
        form.set(field, origin.amount);
      } else if (isConvertible(origin.amount)) {
        void convert(field, origin, product.id, signal);
      }
    }
    if (next === savedUnit()) {
      takeBackPackageUnit();
    } else if (proposedUnit.value === undefined) {
      void keepPackageUnit(product, signal);
    }
  }

  function forget(): void {
    latest.abort();
    unitId = form.values.stockUnitId;
    STOCK_UNIT_AMOUNTS.forEach((field) => delete conversions[field]);
    takeBackPackageUnit();
  }

  watch([() => form.values.stockUnitId, form.loaded], ([next, loaded], [, before]) => {
    const product = saved();
    // an amount that happens to equal the saved one is no sign that the change was given up: only another loaded state is
    if (product === undefined || (loaded !== before
      && !['stockUnitId', ...STOCK_UNIT_AMOUNTS].some((field) => form.holdsInput(field)))) {
      forget(); // loaded, saved or given up
    } else if (next !== '' && next !== unitId) {
      changeUnit(product, next);
    }
  });

  const openState = (field: StockUnitAmount): OpenState | undefined => {
    const state = conversions[field]?.state;
    return state === 'converted' || state === 'leftOut' || !isGiven(field) ? undefined : state;
  };
  return {
    changing: computed(() => {
      const [from, to] = [savedUnit(), form.values.stockUnitId];
      return from === '' || to === '' || from === to ? undefined : { from: choices.unitName(from), to: choices.unitName(to) };
    }),
    packageUnit: computed(() => (proposedUnit.value !== undefined && proposedUnit.value === form.values.purchaseUnitId
      ? choices.unitName(proposedUnit.value) : undefined)),
    inactivePackageUnit: computed(() => (packageUnitId.value !== undefined && packageUnitId.value !== form.values.purchaseUnitId
      && isInactive(packageUnitId.value) ? choices.unitName(packageUnitId.value) : undefined)),
    convertedFrom: (field) => (conversions[field]?.state === 'converted' && isGiven(field) ? conversions[field].origin : undefined),
    isOpen: (field) => ['missing', 'outOfRange', 'failed'].includes(openState(field) ?? ''),
    leaveOut(field) {
      const origin = conversions[field]?.origin;
      if (origin !== undefined) {
        put(field, '', 'leftOut', origin);
      }
    },
    problemOf(field, value) {
      const state = openState(field);
      const origin = conversions[field]?.origin;
      if (value !== '' || state === undefined || origin === undefined) {
        return undefined;
      }
      const args: StoredArgument[] = [{ number: toApiNumber(origin.amount) ?? ZERO }, choices.unitName(origin.unitId), choices.unitName(form.values.stockUnitId)];
      return { code: 'STOCK_UNIT_CHANGED', key: OPEN_TEXTS[state], args };
    },
  };
}
