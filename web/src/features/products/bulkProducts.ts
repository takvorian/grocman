import { shallowRef, type ShallowRef } from 'vue';
import { api, call } from '@/api';
import { enumKey, textKey, useText, type TextKey } from '@/shared/i18n';
import { CHILL_MODES, DUE_TYPES, PRODUCT_KINDS } from '@/shared/i18n/dynamicKeys';
import { listHeaders, pageParams, useListView } from '@/shared/list';
import {
  asListColumns, gridColumns, type CellBlock, type GridOption, type GridValue, type ReadCell,
} from '@/shared/list/grid';
import type { BulkChoices } from './bulkChoices';
import type { ExportedList } from './bulkTransfer';
import { AMOUNT } from './limits';
import { DUE_DAYS, NUTRIENTS, productValues, type ProductForm, type ReferenceField } from './productForm';
import { productFilterParams, useProductFilters, type ProductFilterChoices } from './productFilters';
import type { Product } from './productsApi';

/** The forms of the products as their cells read them: every cell of a row asks for one. */
const forms = new WeakMap<Product, ProductForm>();

function formOf(product: Product): ProductForm {
  const known = forms.get(product) ?? productValues(product);
  forms.set(product, known);
  return known;
}

type FlatField = Exclude<keyof ProductForm, 'nutrition'>;
const value = (field: FlatField) => (product: Product): GridValue => formOf(product)[field];

/** D35: the server refuses days for a product without a due date. */
const noDueDate = (read: ReadCell): CellBlock | undefined => (read('neverExpires') === true
  ? { reason: textKey('web.products.bulk.blocked.neverExpires'), clears: true } : undefined);
const notChilled = (read: ReadCell): CellBlock | undefined => (read('chillMode') === 'NONE'
  ? { reason: textKey('web.products.bulk.blocked.notChilled'), clears: true } : undefined);
/** FM-P-1: a minimum stock is refused without stock tracking; the other setting only has no effect. */
const notTracked = (clears: boolean) => (read: ReadCell): CellBlock | undefined => (read('stockTracked') === false
  ? { reason: textKey('web.products.bulk.blocked.notTracked'), clears } : undefined);

const DECIMAL = { type: 'decimal', fractionDigits: AMOUNT.fractionDigits, width: 7, hiddenByDefault: true } as const;
const BOOLEAN = { type: 'boolean', width: 7 } as const;

/** W06.1: every field of the master data, in the order of the product's page. */
function useBulkColumns(choices: BulkChoices) {
  const { t } = useText();

  const reference = (field: Exclude<ReferenceField, 'nutrition.refUnitId'>, label: TextKey, none?: TextKey) => ({
    key: field, label, type: 'choice', width: 10, read: value(field), none,
    options: (product?: Product) => choices.options(field, product),
    labelOf: (id: string, product?: Product) => choices.labelOf(field, id, product),
  } as const);

  const labelIn = (options: () => readonly GridOption[]) => (id: string): string =>
    options().find((option) => option.value === id)?.label ?? id;
  const kinds = () => PRODUCT_KINDS.map((kind) => ({ value: kind, label: t(enumKey('ProductKind', kind)) }));
  const dueTypes = () => DUE_TYPES.map((type) => ({ value: type, label: t(enumKey('DueType', type)) }));
  const chillModes = () => CHILL_MODES.map((mode) => ({ value: mode, label: t(enumKey('ChillMode', mode)) }));

  return gridColumns<Product>()([
    { key: 'name', label: textKey('web.products.name'), type: 'text', width: 14, read: value('name'), sortField: 'name',
      hideable: false, unique: true },
    { ...reference('productGroupId', textKey('web.products.group'), textKey('web.products.noGroup')),
      sortField: 'productGroup' },
    { ...reference('parentProductId', textKey('web.products.parent'), textKey('web.products.noParent')),
      blocked: (_read, product) => (choices.parents.hasChildren(product)
        ? { reason: textKey('web.products.bulk.blocked.hasChildren'), clears: false, keeps: true } : undefined) },
    { key: 'keyIds', label: textKey('web.products.tags.label'), type: 'choices', width: 12, read: value('keyIds'),
      options: (product) => choices.tagOptions(product), labelOf: (id, product) => choices.tagLabel(id, product) },
    { key: 'description', label: textKey('web.products.description'), type: 'text', multiline: true, width: 16,
      read: value('description') },
    { key: 'labelText', label: textKey('web.products.labelText'), type: 'text', width: 12, read: value('labelText') },
    { key: 'active', label: textKey('web.products.active'), ...BOOLEAN, read: value('active'), sortField: 'active' },
    { key: 'stockTracked', label: textKey('web.products.stockTracked'), ...BOOLEAN, read: value('stockTracked'),
      sortField: 'stockTracked' },
    { key: 'checkStockInRecipes', label: textKey('web.products.checkStockInRecipes'), ...BOOLEAN,
      read: value('checkStockInRecipes') },
    { key: 'freezable', label: textKey('web.products.freezable'), ...BOOLEAN, read: value('freezable') },
    { key: 'kind', label: textKey('web.products.kind'), type: 'choice', width: 9, read: value('kind'), sortField: 'kind',
      hiddenByDefault: true, options: kinds, labelOf: labelIn(kinds) },
    { ...reference('stockUnitId', textKey('web.products.amounts.stockUnit')), hiddenByDefault: true },
    { ...reference('purchaseUnitId', textKey('web.products.amounts.purchaseUnit'),
      textKey('web.products.amounts.noUnit')), hiddenByDefault: true },
    { ...reference('consumeUnitId', textKey('web.products.amounts.consumeUnit'),
      textKey('web.products.amounts.noUnit')), hiddenByDefault: true },
    { ...DECIMAL, key: 'minStockAmount', label: textKey('web.products.minStock'), read: value('minStockAmount'),
      sortField: 'minStockAmount', blocked: notTracked(true) },
    { ...BOOLEAN, key: 'openedCountsAsMissing', label: textKey('web.products.amounts.openedCountsAsMissing'), width: 12,
      read: value('openedCountsAsMissing'), hiddenByDefault: true, blocked: notTracked(false) },
    { ...DECIMAL, key: 'quickConsumeAmount', label: textKey('web.products.amounts.quickConsume'),
      read: value('quickConsumeAmount') },
    { ...reference('defaultStoreId', textKey('web.products.store'), textKey('web.products.noStore')),
      sortField: 'defaultStore', hiddenByDefault: true },
    { ...reference('defaultContainerTypeId', textKey('web.products.amounts.containerType'),
      textKey('web.products.amounts.noContainerType')), hiddenByDefault: true },
    { ...DECIMAL, key: 'tareWeight', label: textKey('web.products.amounts.tareWeight'), read: value('tareWeight') },
    { ...reference('defaultLocationId', textKey('web.products.storage.defaultLocation'),
      textKey('web.products.storage.noLocation')), sortField: 'defaultLocation', hiddenByDefault: true },
    { ...reference('consumeLocationId', textKey('web.products.storage.consumeLocation'),
      textKey('web.products.storage.noLocation')), hiddenByDefault: true },
    { ...BOOLEAN, key: 'moveOnOpen', label: textKey('web.products.storage.moveOnOpen'), width: 12,
      read: value('moveOnOpen'), hiddenByDefault: true },
    { key: 'dueType', label: textKey('web.products.shelfLife.dueType'), type: 'choice', width: 10, read: value('dueType'),
      hiddenByDefault: true, options: dueTypes, labelOf: labelIn(dueTypes) },
    { ...BOOLEAN, key: 'neverExpires', label: textKey('web.products.shelfLife.neverExpires'),
      read: value('neverExpires'), hiddenByDefault: true },
    ...DUE_DAYS.map(({ field, label }) => ({ ...DECIMAL, fractionDigits: 0, key: field, label, read: value(field),
      blocked: noDueDate })),
    { key: 'chillMode', label: textKey('web.products.shelfLife.chillMode'), type: 'choice', width: 10,
      read: value('chillMode'), hiddenByDefault: true, labelOf: labelIn(chillModes),
      options: (_product, read) => chillModes()
        .filter((mode) => mode.value !== 'DAYS_BEFORE_DUE' || read?.('neverExpires') !== true) },
    { ...DECIMAL, fractionDigits: 0, key: 'chillDays', label: textKey('web.products.shelfLife.chillDays'),
      read: value('chillDays'), blocked: notChilled },
    { ...DECIMAL, key: 'nutrition.refAmount', label: textKey('web.products.nutrition.refAmount'),
      read: (product) => formOf(product).nutrition.refAmount },
    { key: 'nutrition.refUnitId', label: textKey('web.products.nutrition.refUnit'), type: 'choice', width: 8,
      hiddenByDefault: true, read: (product) => formOf(product).nutrition.refUnitId,
      none: textKey('web.products.nutrition.refUnitDefault'),
      options: (product) => choices.options('nutrition.refUnitId', product),
      labelOf: (id, product) => choices.labelOf('nutrition.refUnitId', id, product) },
    ...NUTRIENTS.map(({ field, label }) => ({ ...DECIMAL, key: `nutrition.${field}`, label,
      read: (product: Product) => formOf(product).nutrition[field] })),
  ]);
}

const GENERAL = ['productGroupId', 'parentProductId', 'keyIds', 'description', 'labelText', 'active', 'stockTracked',
  'checkStockInRecipes', 'freezable'];
const AMOUNTS = ['stockUnitId', 'purchaseUnitId', 'consumeUnitId', 'minStockAmount', 'openedCountsAsMissing',
  'quickConsumeAmount', 'defaultStoreId', 'defaultContainerTypeId', 'tareWeight'];
const STORAGE = ['defaultLocationId', 'consumeLocationId', 'moveOnOpen', 'freezable', 'dueType', 'neverExpires',
  ...DUE_DAYS.map(({ field }) => field), 'chillMode', 'chillDays'];
const NUTRITION = ['nutrition.refAmount', 'nutrition.refUnitId', ...NUTRIENTS.map(({ field }) => `nutrition.${field}`)];

/** W06.1: the sets of columns the page offers; the first is shown until the user chooses. */
export const COLUMN_SETS = [
  { key: 'general', label: textKey('web.products.general.title'), columns: GENERAL },
  { key: 'amounts', label: textKey('web.products.amounts.title'), columns: AMOUNTS },
  { key: 'storage', label: textKey('web.products.bulk.set.storage'), columns: STORAGE },
  { key: 'nutrition', label: textKey('web.products.nutrition.title'), columns: NUTRITION },
  { key: 'all', label: textKey('web.products.bulk.set.all'),
    columns: ['kind', ...GENERAL, ...AMOUNTS, ...STORAGE, ...NUTRITION] },
] as const;

/** More rows on a page than in an ordinary list: one works through them. */
const PAGE_SIZES = [50, 100, 250, 500];

export function useBulkProducts(choices: BulkChoices, filterChoices: ProductFilterChoices) {
  const columns = useBulkColumns(choices);
  /** W06.5: search, filters and order of the rows shown, as the endpoint takes them, and how many products they find. */
  const answered = shallowRef<ExportedList>();
  const list = useListView({
    viewKey: 'products.bulk',
    title: textKey('web.products.bulk.title'),
    search: textKey('web.products.search'),
    columns: asListColumns(columns),
    rowKey: (product) => product.id,
    defaultSort: { field: 'name', direction: 'asc' },
    pageSizes: PAGE_SIZES,
    filters: useProductFilters(filterChoices),
    load: async (query, signal) => {
      const asked = { sort: query.sort, ...productFilterParams(query) };
      const page = await call(api.listProducts({ query: { ...pageParams(query), ...asked }, signal, headers: listHeaders(query) }));
      if (!signal.aborted) {
        answered.value = { query: asked, found: page.totalElements };
      }
      return page;
    },
  });
  return { columns, list, exported: answered as Readonly<ShallowRef<ExportedList | undefined>> };
}
