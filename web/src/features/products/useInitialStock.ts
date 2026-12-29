import { computed, nextTick, readonly, ref, type ComputedRef, type Ref } from 'vue';
import type { ApiError } from '@/api';
import { useSessionStore } from '@/app/stores/session';
import { useFreezerConfirmations, type FreezerConfirmations, type UnitChoice } from '@/shared/booking/form';
import { rememberFocus } from '@/shared/composables/focusReturn';
import type { Form, Validator } from '@/shared/form';
import type { FormRows } from '@/shared/form/useForm';
import { textKey, type TextKey } from '@/shared/i18n';
import { isRefused, useOfferedLabel, useOfferedRecords } from '@/shared/record';
import type { ChoiceOption } from '@/shared/ui';
import { missingForPreview, type CreationForm } from './creationForm';
import {
  MAX_STOCK_LINES, NO_STOCK_LINE, STOCK_KEY, STOCK_LINES, STOCK_REFERENCES, stockLineAt, type InitialStockLine, type InitialStockRules,
  type StockReference,
} from './initialStock';
import type { ChoiceLists, ProductChoices } from './productChoices';
import type { Product } from './productsApi';
import { useStockPreview, type StockPreview, type StockPreviewOptions } from './stockPreview';

export interface InitialStock {
  readonly form: Form<CreationForm, Product>;
  readonly rows: FormRows<InitialStockLine>;
  readonly lists: ChoiceLists;
  /** The user may book stock (FM-P-6). */
  readonly isOffered: boolean;
  /** Why the product as it is entered now takes no stock. */
  readonly obstacle: ComputedRef<'inactive' | 'notTracked' | undefined>;
  readonly canAdd: ComputedRef<boolean>;
  readonly freezer: FreezerConfirmations;
  readonly addButtonId: string;
  options(field: Exclude<StockReference, 'unit'>): readonly ChoiceOption[];
  /** FM-U-4: the units of a line as the server names them, of its package or of none; before that the stock unit. */
  units(index: number): UnitChoice[];
  /** What the server proposes and would book. */
  readonly proposed: StockPreview;
  /** The entries of the product without which the server cannot be asked. */
  readonly missing: ComputedRef<readonly TextKey[]>;
  readonly rules: InitialStockRules;
  /** Counts the refusals of the key: the keys are not what the page shows, and are read again. */
  readonly keyRefusals: Readonly<Ref<number>>;
  /** The server has refused the creation. */
  refused(error: ApiError): void;
  add(): Promise<void>;
  remove(index: number): Promise<void>;
}

/**
 * W05.4, FM-P-6, D66: the first stock of a product being created. Everything the user leaves alone follows the proposals of the server
 * for the product as it is entered now (`useStockPreview`); nothing is calculated here.
 * `isRepeat`, `isUndecided`: about a creation without an answer (`useCreationRequest`).
 */
export function useInitialStock(form: Form<CreationForm, Product>, choices: ProductChoices,
  { isRepeat, isUndecided }: Pick<StockPreviewOptions, 'isRepeat' | 'isUndecided'>): InitialStock {
  const { lists } = choices;
  const rows = form.rows<InitialStockLine>(STOCK_LINES);
  const labelOf = useOfferedLabel();
  const chosen = (field: StockReference): string[] => rows.items.map((line) => line[field]).filter((id) => id !== '');
  const offered = Object.fromEntries((Object.keys(STOCK_REFERENCES) as StockReference[]).map((field) =>
    [field, useOfferedRecords(lists[STOCK_REFERENCES[field]], () => [], () => chosen(field))])) as
    Record<StockReference, ReturnType<typeof useOfferedRecords>>;

  const obstacle = computed(() => (!form.values.active ? 'inactive' : form.values.stockTracked ? undefined : 'notTracked'));
  const missing = computed(() => (rows.items.length === 0 || obstacle.value !== undefined ? [] : missingForPreview(form)));
  const proposed: StockPreview = useStockPreview({ form, rows, isRepeat, isUndecided, unconfirmed: () => freezer.unconfirmed(),
    isComplete: () => obstacle.value === undefined && missing.value.length === 0 });
  const freezer: FreezerConfirmations = useFreezerConfirmations(form, () => rows.items.map(({ locationId }, index) => {
    const answer = proposed.answered(rows.key(index));
    return { key: rows.key(index), path: stockLineAt(index, 'confirmNotFreezable'), locationId,
      notFreezable: answer?.notFreezable === true && String(answer.location?.id) === locationId };
  }));
  const isKnown = (): boolean => proposed.preview.value.value !== undefined && !proposed.preview.pending.value;

  function unitsOf(index: number): UnitChoice[] {
    const { unit = '', isOfPackage = false } = rows.items[index] ?? {};
    const recordOf = (id: string): UnitChoice | undefined => lists.units.records.value?.find((record) => String(record.id) === id);
    const answer = proposed.preview.value.value;
    const known = answer === undefined ? [recordOf(form.values.stockUnitId)].filter((record) => record !== undefined)
      : isOfPackage ? answer.packageUnits : answer.units;
    const own = known.some(({ id }) => String(id) === unit) ? undefined : recordOf(unit);
    return [...known, ...(own === undefined ? [] : [{ ...own, notOffered: isKnown() }])];
  }

  const keyRefusals = ref(0);
  const addButtonId = form.idOf('initialStockAdd');
  /** `otherwise`: where the control is not on the page. */
  async function focusOn(id: string, otherwise: () => Promise<void> = () => Promise.resolve()): Promise<void> {
    await nextTick();
    const control = document.getElementById(id);
    control?.focus();
    await (control === null ? otherwise() : undefined);
  }
  const available = (field: StockReference): Validator => (value) => (isRefused(offered[field].value, String(value))
    ? { code: 'REFERENCE_UNAVAILABLE', key: textKey('web.products.choice.unavailable') } : undefined);
  return {
    form, rows, lists, obstacle, freezer, addButtonId, proposed, missing, units: unitsOf,
    isOffered: useSessionStore().holdsAny(['STOCK_BOOK']),
    canAdd: computed(() => obstacle.value === undefined && rows.items.length < MAX_STOCK_LINES),
    options: (field) => offered[field].value.map((record) => ({ value: String(record.id), label: labelOf(record) })),
    rules: [available,
      (value) => ((isKnown() || proposed.preview.failed.value) && value === '' ? { code: 'REQUIRED', key: textKey('web.form.required') } : undefined),
      (value) => (value === '' && isKnown() && proposed.stock.value?.keyRequired === true && proposed.stock.value.key === undefined
        ? { code: 'REQUIRED', key: textKey('web.booking.form.keyRequired') } : undefined)],
    keyRefusals: readonly(keyRefusals),
    refused(error) {
      if (error.errorsOf(STOCK_KEY).length > 0) {
        keyRefusals.value += 1;
      }
    },
    add() {
      proposed.dismissNotice();
      rows.add(NO_STOCK_LINE);
      return focusOn(form.idOf(stockLineAt(rows.items.length - 1, 'amount')));
    },
    remove(index) {
      proposed.dismissNotice();
      const returnFocus = rememberFocus();
      rows.remove(index);
      return focusOn(rows.items.length === 0 ? addButtonId
        : form.idOf(stockLineAt(Math.min(index, rows.items.length - 1), 'amount')), returnFocus);
    },
  };
}
