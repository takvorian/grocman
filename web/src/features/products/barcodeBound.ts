import type { Ref } from 'vue';
import { barcodeKey } from './barcodeCodes';
import type { BarcodeLookup } from './barcodeLookup';
import { PACKAGE } from './creationForm';
import type { GivenValues, TakenBack } from './givenValues';
import type { LookupAnswer } from './lookupApi';

export interface BarcodeBoundOptions {
  /** The barcode in its field. */
  code: () => string;
  given: Pick<GivenValues<object, unknown>, 'revoke' | 'restore' | 'reset'>;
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
  readonly takePicture: boolean;
}

/**
 * W05.1, W05.3: what the search gave belongs to the barcode it was found for, and so do the content of the package and the
 * choice of the picture, whoever entered them: none of it stays beside another barcode or without one. What the user
 * entered elsewhere stays. It comes back with the barcode: a typing error put right, or a scan that went into the field
 * and was taken out again, loses nothing.
 */
export function useBarcodeBound({ code, given, lookup, takePicture, search }: BarcodeBoundOptions): BarcodeBound {
  let current = '';
  let kept: Kept | undefined;

  function takeAway(key: string): void {
    const answer = lookup.answer.value;
    const searching = lookup.running.value !== undefined;
    const values = [...given.reset([PACKAGE.amount, PACKAGE.unitId]), ...given.revoke('lookup')];
    if (answer !== undefined || searching || values.length > 0) {
      kept = { key, answer, searching, values, takePicture: takePicture.value };
    }
    lookup.clear();
    takePicture.value = true;
  }

  return {
    codeChanged() {
      const key = barcodeKey(code());
      if (key === current) {
        return;
      }
      takeAway(current);
      current = key;
      if (kept?.key !== key) {
        return;
      }
      const { answer, searching, values } = kept;
      takePicture.value = kept.takePicture;
      kept = undefined;
      given.restore(values);
      if (answer !== undefined) {
        lookup.restore(answer);
      }
      if (searching) {
        search();
      }
    },
    clear() {
      current = '';
      kept = undefined;
    },
  };
}
