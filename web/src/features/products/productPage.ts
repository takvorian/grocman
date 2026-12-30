import type { ComputedRef } from 'vue';
import type { LabelledProduct } from '@/shared/labels';
import type { InlineEditing } from '@/shared/list';
import type { RecordPanelState } from '@/shared/record';
import type { ProductChoices } from './productChoices';
import type { ProductFiguresReading } from './productFigures';
import type { ProductForm } from './productForm';
import type { Product } from './productsApi';
import type { StockUnitChange } from './stockUnitChange';

/**
 * W04.1: what the page of a product hands to every tab. The state lives in the page, so input survives a change of the
 * tab. A tab with requests of its own that change the product sends them with `panel.change`.
 */
export interface ProductPage {
  readonly panel: RecordPanelState<Product, ProductForm>;
  readonly canWrite: boolean;
  /** What the choices of the form offer; absent for a user who may not change the product. */
  readonly choices: ProductChoices | undefined;
  /** FM-U-6: what another stock unit does to the amounts of the form; absent like `choices`. */
  readonly stockUnitChange: StockUnitChange | undefined;
  /** W04.8: the label text while it is edited. */
  readonly labelText: InlineEditing<LabelledProduct, LabelledProduct>;
  /** W04.2: the key figures, which the page reads. */
  readonly figures: ProductFiguresReading;
  /** W04.1: the bookings of the product, which come with it; `undefined` while it is read (again) or could not be. */
  readonly bookings: ComputedRef<number | undefined>;
  /** The product is being read (again). */
  readonly isReading: ComputedRef<boolean>;
  /** The product is read again. */
  refresh(): Promise<void>;
  /**
   * The same because of something the user has not asked for: a failure is no message, only what is not known any more
   * (`bookings`) is not shown.
   */
  follow(): Promise<void>;
  /** A tab changed its entries (conversions, barcodes, state changes): the numbers in the tabs are read again. */
  entriesChanged(): void;
  /** The server told a tab that someone else changed the product: it is read again. */
  productChanged(): void;
  /**
   * Q-UX-1: a tab calls it once it is mounted. A link or "back" that led here went with the tab before, and the focus
   * with it: it goes to `target` then. A focus that is somewhere (on the tab the user pressed) stays, and the tab the
   * page was opened with takes none.
   */
  arrived(target: HTMLElement | null): void;
}
