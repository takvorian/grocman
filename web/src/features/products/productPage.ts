import type { RecordPanelState } from '@/shared/record';
import type { ProductChoices } from './productChoices';
import type { ProductForm } from './productForm';
import type { Product } from './productsApi';

/**
 * W04.1: what the page of a product hands to every tab. The state lives in the page, so input survives a change of the
 * tab. A tab with requests of its own that change the product sends them with `panel.change`.
 */
export interface ProductPage {
  readonly panel: RecordPanelState<Product, ProductForm>;
  readonly canWrite: boolean;
  /** What the choices of the form offer; absent for a user who may not change the product. */
  readonly choices: ProductChoices | undefined;
}
