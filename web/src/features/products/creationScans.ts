import { computed, nextTick, onBeforeUnmount, onMounted, onScopeDispose, readonly, shallowRef, type ComputedRef, type ShallowRef } from 'vue';
import { openConfirmation } from '@/shared/composables/confirmation';
import { trackUnsavedChanges } from '@/shared/form';
import { barcodeOf } from './barcodeCodes';
import { contentOf, isInput, putBack, scannerInput, type InputContent } from './scannerInput';

/** Keys that press the button or link with the focus. */
const PRESSING_KEYS: readonly string[] = ['Enter', ' '];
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

export interface CreationScans {
  /** The barcodes scanned while another product was being entered, the oldest first. */
  readonly waiting: Readonly<ShallowRef<readonly string[]>>;
  /** The next one can be taken in without anything being lost. */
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
 */
export function useCreationScans(options: CreationScansOptions): CreationScans {
  const waiting = shallowRef<readonly string[]>([]);
  const question = openConfirmation();
  const isReplaceable = computed(() => !options.isSaving() && (options.code() === '' || !options.hasInput()));
  onScopeDispose(trackUnsavedChanges(() => waiting.value.length > 0));

  function scanned(text: string, before: InputContent | undefined): void {
    if (before !== undefined) {
      putBack(before);
    }
    const code = barcodeOf(text);
    // into the empty field it is the barcode of this product; elsewhere perhaps that of the next one
    const isMeantHere = before?.element === options.codeInput() || !options.hasInput();
    if (isReplaceable.value && isMeantHere && question.value === null) {
      void nextTick(() => options.take(code)); // once the page shows what was given back, or it would miss the change
    } else if (code !== options.code() && !waiting.value.includes(code)) {
      waiting.value = [...waiting.value, code];
    }
  }
  const noticeScan = scannerInput<InputContent | undefined>({ isBlocked: () => false, before: contentOf, scanned });

  /** What is typed while a save runs is not part of it (`beforeinput` does the same for the other fields). */
  function changesChoiceWhileSaving({ key, target }: KeyboardEvent): boolean {
    return options.isSaving() && target instanceof HTMLSelectElement && !KEYS_TO_LEAVE.includes(key);
  }

  function keyPressed(event: KeyboardEvent): void {
    const kind = noticeScan(event);
    const { key, target } = event;
    if (kind === 'scanned' || (kind === 'following' && !isInput(target) && PRESSING_KEYS.includes(key))) {
      event.preventDefault(); // or the button that has the focus would be pressed
      event.stopPropagation();
      return;
    }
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
  onMounted(() => document.addEventListener('keydown', keyPressed, true));
  onBeforeUnmount(() => document.removeEventListener('keydown', keyPressed, true));

  function forget(): void {
    waiting.value = waiting.value.slice(1);
  }

  return {
    waiting: readonly(waiting),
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
      waiting.value = [];
      return all;
    },
  };
}
