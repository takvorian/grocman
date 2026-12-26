import type { Ref } from 'vue';
import { barcodeKey } from './barcodeCodes';
import type { BarcodeLookup } from './barcodeLookup';
import { NUTRITION_PATHS, PACKAGE, type CreationForm } from './creationForm';
import type { GivenValues, TakenBack } from './givenValues';
import type { GroupDefaults, GroupState } from './groupDefaults';
import type { LookupAnswer } from './lookupApi';
import { NUTRIENTS } from './productForm';

export interface BarcodeBoundOptions {
  /** The barcode in its field. */
  code: () => string;
  given: Pick<GivenValues<CreationForm, unknown>, 'form' | 'originOf' | 'revoke' | 'restore' | 'reset'>;
  group: Pick<GroupDefaults, 'takeAway' | 'restore'>;
  lookup: BarcodeLookup;
  takePicture: Ref<boolean>;
  /** A search the change ended is wanted again. */
  search: () => void;
}

export interface BarcodeBound {
  /** The field of the barcode has another text. */
  codeChanged(): void;
  /** A new product: nothing comes back. */
  clear(): void;
}

/** What went from the page with its barcode. */
interface Kept {
  readonly key: string;
  readonly answer: LookupAnswer | undefined;
  readonly searching: boolean;
  readonly values: readonly TakenBack[];
  /** Of a group the search chose, which goes with it. */
  readonly group: GroupState | undefined;
  readonly takePicture: boolean;
}

/**
 * W05.1, W05.3: what the search gave belongs to the barcode it was found for, and so do the content of the package, its
 * nutrition values and the choice of the picture, whoever entered them: none of it stays beside another barcode or without
 * one. What the user entered elsewhere stays. Nutrition values entered before there was a barcode become those of the first
 * one. All of it comes back with the barcode as it was, emptied fields included: a typing error put right, or a scan that
 * went into the field and was taken out again, changes nothing.
 */
export function useBarcodeBound({ code, given, group, lookup, takePicture, search }: BarcodeBoundOptions): BarcodeBound {
  let current = '';
  let kept: Kept | undefined;
  const nutrients = (): string => JSON.stringify(NUTRIENTS.map(({ field }) => given.form.values.nutrition[field]));
  /** When the barcode came into its field: others since then are of its package. */
  let nutrientsBefore = nutrients();

  function takeAway(key: string): void {
    const answer = lookup.answer.value;
    const searching = lookup.running.value !== undefined;
    const isOfBarcode = answer !== undefined || searching || nutrients() !== nutrientsBefore;
    const groupState = given.originOf('productGroupId') === 'lookup' ? group.takeAway() : undefined;
    const values = [...given.reset([PACKAGE.amount, PACKAGE.unitId, ...(key !== '' && isOfBarcode ? NUTRITION_PATHS : [])]),
      ...given.revoke('lookup')];
    if (answer !== undefined || searching || values.length > 0) {
      kept = { key, answer, searching, values, group: groupState, takePicture: takePicture.value };
    }
    lookup.clear();
    takePicture.value = true;
  }

  function bringBack({ answer, searching, values, group: groupState, takePicture: isTaken }: Kept): void {
    kept = undefined;
    takePicture.value = isTaken;
    given.restore(values);
    if (groupState !== undefined) {
      group.restore(groupState);
    }
    if (answer !== undefined) {
      lookup.restore(answer);
    }
    if (searching) {
      search();
    }
  }

  return {
    codeChanged() {
      const key = barcodeKey(code());
      if (key === current) {
        return;
      }
      takeAway(current);
      current = key;
      nutrientsBefore = nutrients();
      if (kept?.key === key) {
        bringBack(kept);
      }
    },
    clear() {
      current = '';
      kept = undefined;
    },
  };
}
