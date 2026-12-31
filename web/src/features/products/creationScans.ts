import { computed, nextTick, onScopeDispose, readonly, shallowRef, watch, type ComputedRef, type ShallowRef } from 'vue';
import { openConfirmation } from '@/shared/composables/confirmation';
import { contentOf, putBack, type InputContent } from '@/shared/composables/scannerInput';
import { trackUnsavedChanges, type ValidationMessage } from '@/shared/form';
import { textKey } from '@/shared/i18n';
import { placeAround, saidAnew, usePlaceScanner, useSaidAboveDrawer } from '@/shared/scan';
import { barcodeCheck, barcodeOf, isSameBarcode } from './barcodeCodes';

/** Keys that lead out of a select; every other one can change what it has chosen. */
const KEYS_TO_LEAVE: readonly string[] = ['Tab', 'Escape'];

export interface CreationScansOptions {
  /** The part of the page whose fields are filled in. */
  root: Readonly<ShallowRef<HTMLElement | null>>;
  codeInput: () => HTMLElement | null;
  /** The barcode entered now. */
  code: () => string;
  isSaving: () => boolean;
  /** Something but the barcode has been entered. */
  hasInput: () => boolean;
  /** Takes the barcode in and searches for it. */
  take: (code: string) => void;
  /** Enter in the field of the barcode. */
  entered: () => void;
  /** Ctrl + Enter. */
  save: () => void;
}

/** A scan that is no barcode, such as the label of a product. */
export interface RefusedScan {
  readonly code: string;
  readonly reason: ValidationMessage;
}

interface Said {
  readonly count: number;
}

export interface CreationScans {
  /** A code read for the field of the barcode, by the camera: as if a hand scanner had typed it there. */
  scannedIntoCode(code: string): void;
  /** The last scan, if it could not be taken; until the next one. */
  readonly refused: Readonly<ShallowRef<RefusedScan & Said | undefined>>;
  dismissRefused(): void;
  /** The last scan, if it was the barcode of the product being entered once more; until the next one. */
  readonly repeated: Readonly<ShallowRef<{ readonly code: string } & Said | undefined>>;
  dismissRepeated(): void;
  /** The barcodes scanned while another product was being entered, the oldest first. */
  readonly waiting: ComputedRef<readonly string[]>;
  /** Another one with every scan that waits, also of a barcode that waits already (`saidAnew`). */
  readonly waitingCount: ComputedRef<number>;
  /** The next one can be taken in without anything being lost, unless a save runs. */
  readonly isReplaceable: ComputedRef<boolean>;
  /** Takes the next waiting barcode, if there is one. */
  next(): void;
  /** Forgets the next one. */
  forget(): void;
  /** Empties the list; what was in it. */
  removeAll(): readonly string[];
}

/**
 * W05.1, W05.5: a hand scanner beside the creation of a product. It types the code and sends Enter, wherever the focus is:
 * Enter in a field therefore never saves. A scan is taken as a whole, and the field it was typed into gets back what it had.
 * Its barcode is searched for at once, or waits visibly while a product is being entered or saved, or a question is open.
 * What is no barcode is refused at once with its reason.
 */
export function useCreationScans(options: CreationScansOptions): CreationScans {
  const queue = shallowRef<{ codes: readonly string[]; count: number }>({ codes: [], count: 0 });
  const waiting = computed(() => queue.value.codes);
  const refused = shallowRef<RefusedScan & Said>();
  const repeated = shallowRef<{ code: string } & Said>();
  useSaidAboveDrawer(() => options.root.value, () => (refused.value === undefined ? undefined
    : { key: textKey('web.lookup.refused'), args: [refused.value.code, { key: refused.value.reason.key, args: refused.value.reason.args }] }));
  useSaidAboveDrawer(() => options.root.value, () => (repeated.value === undefined ? undefined
    : { key: textKey('web.lookup.repeated'), args: [repeated.value.code] }));
  useSaidAboveDrawer(() => options.root.value, () => (queue.value.codes.length === 0 ? undefined
    : { key: textKey('web.lookup.waiting.ready'), args: [queue.value.codes.join(', ')] }));
  watch(options.code, () => {
    repeated.value = undefined; // it was about the barcode of before
  });
  const question = openConfirmation();
  const isReplaceable = computed(() => options.code() === '' || !options.hasInput());
  onScopeDispose(trackUnsavedChanges(() => waiting.value.length > 0));

  function scanned(text: string, before: InputContent | undefined): void {
    if (before !== undefined) {
      putBack(before);
    }
    const code = barcodeOf(text);
    const reason = barcodeCheck(code);
    refused.value = reason === undefined ? undefined : saidAnew({ code, reason });
    repeated.value = undefined;
    if (reason !== undefined) {
      return;
    }
    // into the empty field it is the barcode of this product; elsewhere perhaps that of the next one
    const isMeantHere = before?.element === options.codeInput() || !options.hasInput();
    if (!options.isSaving() && isReplaceable.value && isMeantHere && question.value === null) {
      void nextTick(() => options.take(code)); // once the page shows what was given back, or it would miss the change
    } else if (isSameBarcode(options.code(), code)) {
      repeated.value = saidAnew({ code });
    } else {
      const isKnown = waiting.value.some((known) => isSameBarcode(known, code));
      queue.value = saidAnew({ codes: isKnown ? waiting.value : [...waiting.value, code] });
    }
  }

  /** What is typed while a save runs is not part of it (`beforeinput` does the same for the other fields). */
  function changesChoiceWhileSaving({ key, target }: KeyboardEvent): boolean {
    return options.isSaving() && target instanceof HTMLSelectElement && !KEYS_TO_LEAVE.includes(key);
  }

  function keyInPlace(event: KeyboardEvent): void {
    const { key, target } = event;
    if (!(target instanceof Node && options.root.value?.contains(target) === true)) {
      return;
    }
    if (changesChoiceWhileSaving(event)) {
      event.preventDefault();
    } else if (key === 'Enter' && event.ctrlKey) {
      event.preventDefault();
      options.save();
    } else if (key === 'Enter' && target instanceof HTMLInputElement) {
      event.preventDefault(); // or the browser would send the form
      if (target === options.codeInput()) {
        options.entered();
      }
    }
  }
  usePlaceScanner<InputContent | undefined>({
    place: () => placeAround(options.root.value), belowQuestions: true, isBlocked: () => false, before: contentOf, scanned, keyInPlace });

  function forget(): void {
    queue.value = { ...queue.value, codes: waiting.value.slice(1) };
  }

  return {
    scannedIntoCode: (code) => scanned(code, contentOf(options.codeInput())),
    waiting,
    waitingCount: computed(() => queue.value.count),
    refused: readonly(refused),
    dismissRefused() {
      refused.value = undefined;
    },
    repeated: readonly(repeated),
    dismissRepeated() {
      repeated.value = undefined;
    },
    isReplaceable,
    next() {
      const [code] = waiting.value;
      if (code !== undefined) {
        forget();
        options.take(code);
      }
    },
    forget,
    removeAll() {
      const all = waiting.value;
      queue.value = { ...queue.value, codes: [] };
      return all;
    },
  };
}
