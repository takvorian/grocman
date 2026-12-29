import { computed, nextTick, watch, type ComputedRef } from 'vue';
import { useSessionStore } from '@/app/stores/session';
import { useFreezerConfirmations, type FreezerConfirmations } from '@/shared/booking/form';
import { rememberFocus } from '@/shared/composables/focusReturn';
import type { Form, Validator } from '@/shared/form';
import type { FormRows } from '@/shared/form/useForm';
import { textKey } from '@/shared/i18n';
import { isRefused, useOfferedLabel, useOfferedRecords } from '@/shared/record';
import type { ChoiceOption } from '@/shared/ui';
import type { CreationForm } from './creationForm';
import {
  MAX_STOCK_LINES, NO_STOCK_LINE, STOCK_BOOKING, STOCK_LINES, STOCK_REFERENCES, stockLineAt, type InitialStockLine, type StockReference,
} from './initialStock';
import type { ChoiceLists, ProductChoices } from './productChoices';
import type { Product } from './productsApi';

const FREEZER = 'FREEZER';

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
  /** The units that can be chosen now, and those chosen. */
  readonly units: ComputedRef<NonNullable<ChoiceLists['units']['records']['value']>>;
  available(field: StockReference): Validator;
  add(): Promise<void>;
  remove(index: number): Promise<void>;
}

/**
 * W05.4, FM-P-6: the first stock of a product being created. Unit and location of a line follow the product until the user
 * changes them; what the server works out (dates, tare, container) is left empty and named as such: there is no preview for a
 * product that does not exist yet, and nothing is calculated here in its place.
 */
export function useInitialStock(form: Form<CreationForm, Product>, choices: ProductChoices): InitialStock {
  const { lists } = choices;
  const rows = form.rows<InitialStockLine>(STOCK_LINES);
  const labelOf = useOfferedLabel();
  const chosen = (field: StockReference): string[] => rows.items.map((line) => line[field]).filter((id) => id !== '');
  const offered = Object.fromEntries((Object.keys(STOCK_REFERENCES) as StockReference[]).map((field) =>
    [field, useOfferedRecords(lists[STOCK_REFERENCES[field]], () => [], () => chosen(field))])) as
    Record<StockReference, ReturnType<typeof useOfferedRecords>>;

  function proposeForLines(): void {
    const { purchaseUnitId, stockUnitId, defaultLocationId } = form.values;
    rows.items.forEach((_line, index) => {
      form.propose(stockLineAt(index, 'unit'), purchaseUnitId || stockUnitId);
      form.propose(stockLineAt(index, 'locationId'), defaultLocationId);
    });
  }
  watch(() => [form.values.purchaseUnitId, form.values.stockUnitId, form.values.defaultLocationId], proposeForLines);
  /** A key belongs to the type of the booking. */
  watch(() => form.values.initialStockBooking.type, () => form.set(`${STOCK_BOOKING}.keyId`, ''));

  const isFreezer = (id: string): boolean => lists.locations.records.value?.find((location) => String(location.id) === id)?.type === FREEZER;
  const freezer = useFreezerConfirmations(form, () => rows.items.map(({ locationId }, index) => ({
    key: rows.key(index), path: stockLineAt(index, 'confirmNotFreezable'), locationId,
    notFreezable: !form.values.freezable && isFreezer(locationId),
  })));

  const addButtonId = form.idOf('initialStockAdd');
  /** `otherwise`: where the control is not on the page. */
  async function focusOn(id: string, otherwise: () => Promise<void> = () => Promise.resolve()): Promise<void> {
    await nextTick();
    const control = document.getElementById(id);
    control?.focus();
    await (control === null ? otherwise() : undefined);
  }
  const obstacle = computed(() => (!form.values.active ? 'inactive' : form.values.stockTracked ? undefined : 'notTracked'));
  return {
    form, rows, lists, obstacle, freezer, addButtonId,
    isOffered: useSessionStore().holdsAny(['STOCK_BOOK']),
    canAdd: computed(() => obstacle.value === undefined && rows.items.length < MAX_STOCK_LINES),
    options: (field) => offered[field].value.map((record) => ({ value: String(record.id), label: labelOf(record) })),
    units: computed(() => (lists.units.records.value ?? []).filter(({ id, active }) => active || chosen('unit').includes(String(id)))),
    available: (field) => (value) => (isRefused(offered[field].value, String(value))
      ? { code: 'REFERENCE_UNAVAILABLE', key: textKey('web.products.choice.unavailable') } : undefined),
    add() {
      rows.add(NO_STOCK_LINE);
      proposeForLines();
      return focusOn(form.idOf(stockLineAt(rows.items.length - 1, 'amount')));
    },
    remove(index) {
      const returnFocus = rememberFocus();
      rows.remove(index);
      return focusOn(rows.items.length === 0 ? addButtonId
        : form.idOf(stockLineAt(Math.min(index, rows.items.length - 1), 'amount')), returnFocus);
    },
  };
}
