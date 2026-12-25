import { readonly, ref, type Ref } from 'vue';
import { isApiError } from '@/api';
import { maxLength } from '@/shared/form';
import { useInlineEditing, type InlineEditing } from '@/shared/list';
import { saveLabelText, type PrintListEntry } from './labelsApi';
import { LABEL_TEXT_MAX_LENGTH } from './limits';
import type { PrintList } from './printList';

type Product = PrintListEntry['product'];
/** The product refused because it was deleted meanwhile. */
const UNKNOWN_ID = 'UNKNOWN_ID';

export interface LabelTexts {
  /** The open edits, by the id of the product. */
  readonly editing: InlineEditing<Product, Product>;
  /** The changed text of a product that is not saved yet; `undefined` when it is the saved one. */
  draftOf(product: Product): string | undefined;
  /** The names of the products with such a text. */
  unsaved(): string[];
  /** A text is being saved now. */
  isSaving(): boolean;
  /** How many saves were refused or lost their answer so far. */
  readonly failures: Readonly<Ref<number>>;
}

/** W27.1: the label texts of the listed products, edited in the table and saved at the product, one by one. */
export function useLabelTexts(list: PrintList): LabelTexts {
  const failures = ref(0);
  const editing = useInlineEditing<Product, Product>({
    rules: () => [maxLength(LABEL_TEXT_MAX_LENGTH)],
    async send(product, text) {
      try {
        const { id, version, name, labelText, active } = await saveLabelText(product, text);
        const saved = { id, version, name, labelText, active };
        list.productSaved(saved);
        return saved;
      } catch (error) {
        failures.value += 1;
        if (isApiError(error) && error.fieldErrors.some(({ code }) => code === UNKNOWN_ID)) {
          void list.read(); // the entry goes with its product
        }
        throw error;
      }
    },
    current: async ({ id }) => {
      await list.read();
      return list.entries.value.find(({ product }) => product.id === id)?.product;
    },
    adopt: (_product, saved) => saved,
  });

  function draftOf({ id }: Product): string | undefined {
    const edit = editing.edit(String(id));
    return edit === undefined || edit.draft === edit.original ? undefined : edit.draft;
  }

  return {
    editing,
    draftOf,
    unsaved: () => list.entries.value.filter(({ product }) => draftOf(product) !== undefined)
      .map(({ product }) => product.name),
    isSaving: () => [...editing.edits.values()].some(({ busy }) => busy),
    failures: readonly(failures),
  };
}

