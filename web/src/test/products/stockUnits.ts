import { problemResponse } from '@/test/fakeServer';
import { serverText, type Violation } from '@/test/masterData/masterDataServer';
import { follow, pathBetween, storedAmount } from '@/test/units/resolution';
import type { ConversionOwners, UnitsState } from '@/test/units/unitsServer';

/**
 * Test support only: what another stock unit does to a product (backend `StockUnitChanges`, `StockUnitConversion`; FM-U-6,
 * D68), for the single save, the bulk change and the CSV import of the test server.
 */

/** One stock entry of a product, in its stock unit. */
export interface StoredStock {
  id: number;
  productId: number;
  amount: number;
  locationId: number;
  barcodeId?: number | undefined;
  /** Used up: it keeps the unit of its time. */
  closed?: boolean;
  dueDate?: string | undefined;
  chillFrom?: string | undefined;
  purchasedOn?: string | undefined;
  opened?: boolean | undefined;
  storeId?: number | undefined;
  containerTypeId?: number | undefined;
  tareWeight?: number | undefined;
  price?: number | undefined;
  note?: string | undefined;
}

interface Changing {
  id: number;
  name: string;
  stockUnitId: number;
  purchaseUnitId?: number | undefined;
  minStockAmount?: number | undefined;
  quickConsumeAmount?: number | undefined;
  /** How many entries it has; those not among `stock` are taken as open ones without a barcode. */
  stockEntries: number;
}
type Amounts = Pick<Changing, 'minStockAmount' | 'quickConsumeAmount'>;
type AfterChange = Amounts & Pick<Changing, 'stockUnitId' | 'purchaseUnitId'>;

const MEASURES: readonly string[] = ['WEIGHT', 'VOLUME', 'KITCHEN'];
/** What refuses only the change of the stock unit, with the code of the answer; the first one found counts. */
const REFUSALS = [
  ['PACKAGE_UNIT_REQUIRED', 'PACKAGE_UNIT_REQUIRED'], ['STOCK_UNIT_NOT_CONVERTIBLE', 'STOCK_UNIT_NOT_CONVERTIBLE'],
  ['CONVERSION_NOT_FOUND', 'STOCK_UNIT_NOT_CONVERTIBLE'], ['STOCK_UNIT_OUT_OF_RANGE', 'STOCK_UNIT_OUT_OF_RANGE'],
] as const;

/** `StockUnitChanges.refusal`: 422 when nothing else is refused. */
export function refusedStockUnit(violations: readonly Violation[]): Response | undefined {
  const isOnly = violations.every(({ code }) => REFUSALS.some(([refused]) => refused === code));
  const answer = REFUSALS.find(([refused]) => violations.some(({ code }) => code === refused))?.[1];
  return !isOnly || answer === undefined ? undefined : problemResponse(422, answer, serverText(`server.error.${answer}`), {
    errors: violations.map(({ field, code, args = [] }) => ({ field, code, message: serverText(`server.validation.${code}`, ...args) })) });
}

export interface StockUnits {
  /** Refusals of the change, and nothing for a product that keeps its unit. */
  violations(current: Changing | undefined, after: AfterChange): Violation[];
  /** The amounts the request does not name, converted, with what refuses them (`PATCH`, CSV import; never `PUT`). */
  converted<T extends AfterChange>(current: Changing | undefined, after: T, isNamed: (field: keyof Amounts) => boolean):
    { after: T; violations: Violation[] };
  /** Converts the open entries, before the product is stored. */
  restate(current: Changing, stockUnitId: number): void;
}

export function stockUnitsOf(units: UnitsState, owners: ConversionOwners, stock: StoredStock[]): StockUnits {
  const unitOf = (id: number | undefined) => units.units.find((unit) => unit.id === id);
  const changes = (current: Changing | undefined, { stockUnitId }: AfterChange): current is Changing =>
    current !== undefined && current.stockUnitId !== stockUnitId && unitOf(stockUnitId) !== undefined;
  /** The amount in the new unit; `undefined` without a way, `null` when it cannot be stored. */
  function convert(current: Changing, amount: number, stockUnitId: number, barcodeId?: number): number | null | undefined {
    const steps = pathBetween(units, owners, current.stockUnitId, stockUnitId, { productId: current.id, barcodeId });
    if (steps === undefined) {
      return undefined;
    }
    const result = storedAmount(follow(steps, amount));
    return result === undefined || (amount !== 0 && result === 0) ? null : result;
  }
  const argsOf = (current: Changing, stockUnitId: number): string[] =>
    [unitOf(current.stockUnitId)?.name ?? '', unitOf(stockUnitId)?.name ?? '', current.name];

  /** The unit of the packages whose barcodes would lose their conversion. */
  function lostPackage(current: Changing, { stockUnitId, purchaseUnitId }: AfterChange): number | undefined {
    const [purchase, unit] = [unitOf(purchaseUnitId), unitOf(stockUnitId)];
    const kept = purchase !== undefined ? (MEASURES.includes(purchase.kind) ? undefined : purchase.id)
      : unit?.kind === 'PACKAGE' ? unit.id : undefined;
    return units.conversions.find(({ scope, barcodeId, fromUnitId }) => scope === 'BARCODE' && barcodeId !== undefined
      && owners.barcode(barcodeId)?.productId === current.id && fromUnitId !== kept)?.fromUnitId;
  }

  return {
    violations(current, after) {
      if (!changes(current, after) || (after.purchaseUnitId !== undefined && unitOf(after.purchaseUnitId) === undefined)) {
        return [];
      }
      const args = argsOf(current, after.stockUnitId);
      const lost = lostPackage(current, after);
      if (lost !== undefined) {
        return [{ field: 'purchaseUnitId', code: 'PACKAGE_UNIT_REQUIRED', args: [unitOf(lost)?.name ?? '', ...args.slice(1)] }];
      }
      const known = stock.filter(({ productId }) => productId === current.id);
      const open = [...known.filter(({ closed }) => closed !== true),
        ...Array.from({ length: Math.max(0, current.stockEntries - known.length) }, () => ({ amount: 1, barcodeId: undefined }))];
      if (open.length === 0 && known.length === 0) {
        return [];
      }
      const results = (open.length > 0 ? open : [{ amount: 1, barcodeId: undefined }, ...known])
        .map(({ amount, barcodeId }) => convert(current, open.length > 0 ? amount : 1, after.stockUnitId, barcodeId));
      const isRefused = open.length > 0 ? results.includes(undefined) : results.every((result) => result === undefined);
      const code = isRefused ? 'STOCK_UNIT_NOT_CONVERTIBLE'
        : open.length > 0 && results.includes(null) ? 'STOCK_UNIT_OUT_OF_RANGE' : undefined;
      return code === undefined ? [] : [{ field: 'stockUnitId', code, args }];
    },
    converted(current, after, isNamed) {
      if (!changes(current, after)) {
        return { after, violations: [] };
      }
      const amounts: Amounts = {};
      const violations = (['quickConsumeAmount', 'minStockAmount'] as const).flatMap((field): Violation[] => {
        const amount = after[field];
        if (amount === undefined || isNamed(field)) {
          return [];
        }
        const result = convert(current, amount, after.stockUnitId);
        if (typeof result === 'number') {
          amounts[field] = result;
          return [];
        }
        return [{ field, code: result === undefined ? 'CONVERSION_NOT_FOUND' : 'STOCK_UNIT_OUT_OF_RANGE', args: argsOf(current, after.stockUnitId) }];
      });
      return { after: { ...after, ...amounts }, violations };
    },
    restate(current, stockUnitId) {
      for (const entry of stock.filter(({ productId, closed }) => productId === current.id && closed !== true)) {
        entry.amount = convert(current, entry.amount, stockUnitId, entry.barcodeId) ?? entry.amount;
      }
    },
  };
}
