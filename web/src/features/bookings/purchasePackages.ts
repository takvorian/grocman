import { api, call, isApiError, type UnitRef } from '@/api';
import { amountInput, type AmountInput, type ScannedPackage } from '@/shared/booking/form';
import { fromApiNumber, isCanonicalDecimal, toApiNumber } from '@/shared/format';

/** The kinds of unit a barcode has a conversion of its own for (D40); of any other one a package is not "1". */
const PACKAGE_KINDS: readonly string[] = ['COUNT', 'PACKAGE'];
/** `DECIMAL(15,4)`: what adding two amounts can have. */
const DECIMALS = 4;

/**
 * W19.4, FM-P-4, D40: one package of a barcode as it is entered: one purchase unit, which the server converts with the barcode's
 * own conversion, else its content. A content in the purchase unit itself has no such conversion: a tray of 12 packs is 12 of them,
 * not one. Neither is known of every barcode: then the user enters the amount.
 *
 * @param enterable the units an amount of this package can be entered in, if they are known (FM-U-5)
 */
export async function onePackage(productId: number, { amount, unit }: ScannedPackage,
  enterable: readonly UnitRef[] | undefined):
  Promise<AmountInput | undefined> {
  let packageUnit: UnitRef | undefined;
  try {
    ({ purchaseUnit: packageUnit } = await call(api.getProduct({ path: { id: productId } })));
  } catch (error) {
    if (!isApiError(error)) {
      throw error;
    }
    packageUnit = undefined; // the content is right in any case, only less handy
  }
  const content = amount === undefined || unit === undefined ? undefined : amountInput({ amount, unit });
  if (packageUnit !== undefined && content?.unit !== String(packageUnit.id) && PACKAGE_KINDS.includes(packageUnit.kind)
    && enterable?.some(({ id }) => id === packageUnit?.id) === true) {
    return { amount: '1', unit: String(packageUnit.id) };
  }
  return content;
}

/** One package more of an amount in the same unit; exact, as both have at most 4 decimals. */
export function onePackageMore(entered: string, one: string): string {
  const [before, more] = [entered, one].map((value) => (isCanonicalDecimal(value) ? toApiNumber(value) : null));
  return before === null || before === undefined || more === null || more === undefined ? entered
    : fromApiNumber(Number((before + more).toFixed(DECIMALS)));
}
