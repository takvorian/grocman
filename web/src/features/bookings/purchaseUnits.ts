import { computed, watch, type ComputedRef } from 'vue';
import type { PurchaseLineRequest, UnitRef } from '@/api';
import {
  isEntered, lineAt, useEnterableUnits, type BookedProduct, type BookingForm, type EnterableUnits,
} from '@/shared/booking/form';
import { valueAt } from '@/shared/form/paths';
import type { PurchaseLine, PurchaseValues } from './purchaseRequest';

export interface PurchaseUnits {
  readonly units: EnterableUnits;
  /** An entry has no unit yet because the units of the product are still being read. */
  readonly isAwaited: ComputedRef<boolean>;
  isAwaitedAt: (index: number) => boolean;
  /** Resolves once no unit is awaited any more, whether they could be read or not. */
  settled(): Promise<void>;
  /** The lines as the preview is asked: see `isAskedInStockUnit`. */
  enterable(lines: readonly PurchaseLineRequest[]): PurchaseLineRequest[];
}

const unitAt = (index: number): string => `${lineAt(index)}.unit`;

/**
 * FM-U-5: the units of the entries of a purchase, each with the package of its own, and the unit the server is asked
 * with.
 */
export function usePurchaseUnits(booking: BookingForm<PurchaseValues>, product: BookedProduct,
  named: () => readonly (UnitRef | undefined)[]): PurchaseUnits {
  const { form } = booking;
  const lines = (): readonly PurchaseLine[] => form.values.lines;
  const units = useEnterableUnits({
    product: () => product.chosen.value, booking, fields: () => lines().map((_line, index) => unitAt(index)),
    packageOf: (field) => String(valueAt(form.values, field.replace(/unit$/, 'productBarcodeId'))),
    named,
  });
  const isReadingDetails = (): boolean => product.details.value.value === undefined && !product.details.failed.value;
  const isAwaitedAt = (index: number): boolean => product.chosen.value !== undefined && !isEntered(form, unitAt(index))
    && (isReadingDetails() || units.isLoading(unitAt(index)));
  const isAwaited = computed(() => lines().some((_line, index) => isAwaitedAt(index)));

  /**
   * STANDS IN FOR THE SERVER, TO BE REMOVED: the preview proposes the purchase unit also where it does not convert, as
   * without the barcode its conversion belongs to, and then refuses its own proposal. Until it proposes only units that
   * can be entered, it is asked with the stock unit there, which always can be, and also where the units could not be
   * read. This function, `enterable` and `settled` before a preview go when the server does that itself.
   *
   * It decides only what the server is asked. What is booked is the unit in the field, which `useProposals` has shown
   * before (D62); and beside an amount the unit shown never becomes another one, or 3 packages would turn into 3 g.
   */
  function isAskedInStockUnit(index: number): boolean {
    const stockUnit = product.chosen.value?.stockUnit.id;
    const details = product.details.value.value;
    const usual = details?.purchaseUnit?.id;
    const line = lines()[index];
    if (line === undefined || isAwaitedAt(index)
      || (details !== undefined && (usual === undefined || usual === stockUnit))) {
      return false; // not asked yet, or the server proposes the stock unit itself
    }
    if (line.amount !== '' && line.unit !== '') {
      return line.unit === String(stockUnit);
    }
    return usual === undefined || !units.offers(unitAt(index), String(usual));
  }

  return {
    units, isAwaited, isAwaitedAt,
    settled: () => new Promise((resolve) => {
      if (isAwaited.value) {
        watch(isAwaited, () => resolve(), { once: true, flush: 'sync' });
      } else {
        resolve();
      }
    }),
    enterable: (asked) => asked.map((line, index) => (line.unit === undefined && isAskedInStockUnit(index)
      ? { ...line, unit: String(product.chosen.value?.stockUnit.id) } : line)),
  };
}
