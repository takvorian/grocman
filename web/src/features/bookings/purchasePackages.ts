import { api, call, isApiError, type ProductResponse, type UnitRef } from '@/api';
import { amountInput, type AmountInput, type ScannedPackage } from '@/shared/booking/form';
import { fromApiNumber, isCanonicalDecimal, toApiNumber } from '@/shared/format';

/** The kinds of unit a barcode has a conversion of its own for (D40); of any other one a package is not "1". */
const PACKAGE_KINDS: readonly string[] = ['COUNT', 'PACKAGE'];
/** `DECIMAL(15,4)`: what adding two amounts can have. */
const DECIMALS = 4;

/** The purchase unit of a product if a package is one of it: the unit says so itself, the product names it only. */
async function packageUnitOf({ purchaseUnit }: Pick<ProductResponse, 'purchaseUnit'>): Promise<UnitRef | undefined> {
  if (purchaseUnit === undefined) {
    return undefined;
  }
  const { kind } = await call(api.getUnit({ path: { id: purchaseUnit.id } }));
  return PACKAGE_KINDS.includes(kind) ? purchaseUnit : undefined;
}

/** What one scanned package is as an amount of a purchase, and the units that go with it. */
export interface PackageAmount {
  readonly amount: AmountInput | undefined;
  readonly unit: UnitRef | undefined;
}

/**
 * FM-P-4, D40: one package of a barcode as it is entered: one purchase unit, which the server converts with the barcode's own
 * conversion, else its content. Neither is known of every barcode: then the user enters the amount.
 */
export async function onePackage(productId: number, { amount, unit }: ScannedPackage): Promise<PackageAmount> {
  let packageUnit: UnitRef | undefined;
  try {
    packageUnit = await packageUnitOf(await call(api.getProduct({ path: { id: productId } })));
  } catch (error) {
    if (!isApiError(error)) {
      throw error;
    }
    packageUnit = undefined; // the content is right in any case, only less handy
  }
  if (packageUnit !== undefined) {
    return { amount: { amount: '1', unit: String(packageUnit.id) }, unit: packageUnit };
  }
  return { amount: amount === undefined || unit === undefined ? undefined : amountInput({ amount, unit }), unit };
}

/** One package more of an amount in the same unit; exact, as both have at most 4 decimals. */
export function onePackageMore(entered: string, one: string): string {
  const [before, more] = [entered, one].map((value) => (isCanonicalDecimal(value) ? toApiNumber(value) : null));
  return before === null || before === undefined || more === null || more === undefined ? entered
    : fromApiNumber(Number((before + more).toFixed(DECIMALS)));
}
