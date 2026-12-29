import type { ProductCreateRequest } from '@/api';
import type { FormRules, Validator } from '@/shared/form';
import { valueAt } from '@/shared/form/paths';
import { fromApiNumber, toApiNumber } from '@/shared/format';
import { textKey, type TextKey } from '@/shared/i18n';
import { barcodeOf, validBarcode } from './barcodeCodes';
import { amountRules, contentComplete } from './barcodeContent';
import { enteredStock, INITIAL_STOCK_LABELS, initialStockBody, initialStockRules, NO_INITIAL_STOCK, type InitialStockForm,
  type InitialStockRules } from './initialStock';
import type { Suggestion } from './lookupApi';
import {
  NEW_PRODUCT, NUTRIENTS, PRODUCT_LABELS, productBody, productRules, type Availability, type ProductForm,
} from './productForm';

/** The barcode a product is created with, and what one package with it contains. */
interface PackageForm {
  barcode: string;
  amount: string;
  unitId: string;
}

/** W05: a new product together with its barcode and its first stock, which the server creates in one go or not at all. */
export interface CreationForm extends ProductForm, InitialStockForm {
  barcodes: [PackageForm];
}

/** The paths of the barcode, as the server names them in its errors. */
export const PACKAGE = {
  barcode: 'barcodes[0].barcode',
  amount: 'barcodes[0].amount',
  unitId: 'barcodes[0].unitId',
} as const;

export const NEW_CREATION: CreationForm = { ...NEW_PRODUCT, ...NO_INITIAL_STOCK,
  barcodes: [{ barcode: '', amount: '', unitId: '' }] };

/**
 * `free`: the barcode is not known to belong to another product; `unitAvailable`: the unit can still be chosen; `stock`: the rules
 * of the first stock.
 */
export function creationRules(availability: () => Availability | undefined, free: Validator, unitAvailable: Validator,
  stock: InitialStockRules): FormRules {
  return {
    ...productRules(availability),
    ...initialStockRules(...stock),
    'barcodes[].barcode': [validBarcode, free],
    'barcodes[].amount': amountRules(PACKAGE.unitId),
    'barcodes[].unitId': [contentComplete(PACKAGE.amount), unitAvailable],
  };
}

export const CREATION_LABELS: Readonly<Record<string, TextKey>> = {
  ...PRODUCT_LABELS,
  ...INITIAL_STOCK_LABELS,
  'barcodes[].barcode': textKey('web.products.barcodes.code'),
  'barcodes[].amount': textKey('web.products.barcodes.amount'),
  'barcodes[].unitId': textKey('web.products.barcodes.unit'),
  'nutrition.refAmount': textKey('web.products.nutrition.refAmount'),
  'nutrition.refUnitId': textKey('web.products.nutrition.refUnit'),
  ...Object.fromEntries(NUTRIENTS.map(({ field, label }) => [`nutrition.${field}`, label])),
};

/** The form shows every default, so the server adds none (`useDefaults: false`, D36 b). */
export function creationBody({ barcodes: [entered], initialStock, initialStockBooking, ...product }: CreationForm): ProductCreateRequest {
  const barcode = barcodeOf(entered.barcode);
  return {
    ...productBody(product), useDefaults: false,
    barcodes: barcode === '' ? undefined : [{ barcode, ...contentBody(entered) }],
    ...initialStockBody({ initialStock, initialStockBooking }, { barcode, neverExpires: product.neverExpires }),
  };
}

/**
 * W05.4: the product as it is entered now, as the preview is asked about its first stock: without what the user has not entered there, and
 * without what says nothing about stock (texts, tags, nutrition).
 */
export function previewBody(values: CreationForm, isSent: (path: string) => boolean): ProductCreateRequest {
  const { description, labelText, keyIds, nutrition } = NEW_PRODUCT;
  const { initialStockBooking, ...body } = creationBody({ ...values, description, labelText, keyIds, nutrition,
    ...enteredStock(values, isSent) });
  return { ...body, ...(initialStockBooking === undefined ? {} : { initialStockBooking: { ...initialStockBooking, useDefaults: true } }) };
}

/** The fields that always stand on the page, as they are called there. */
const VISIBLE_LABELS: Readonly<Record<string, TextKey>> = {
  name: textKey('web.products.name'),
  stockUnitId: textKey('web.products.amounts.stockUnit'),
  purchaseUnitId: textKey('web.products.amounts.purchaseUnit'),
  consumeUnitId: textKey('web.products.amounts.consumeUnit'),
  quickConsumeAmount: textKey('web.products.amounts.quickConsume'),
  tareWeight: textKey('web.products.amounts.tareWeight'),
  defaultStoreId: textKey('web.products.store'),
  defaultContainerTypeId: textKey('web.products.amounts.containerType'),
  defaultLocationId: textKey('web.products.storage.defaultLocation'),
  consumeLocationId: textKey('web.products.storage.consumeLocation'),
  productGroupId: textKey('web.products.group'),
  parentProductId: textKey('web.products.parent'),
  chillMode: textKey('web.products.shelfLife.chillMode'),
};

/** What a product needs before the server can be asked about its first stock; the days for chilling only while something is chilled. */
export function missingForPreview(values: CreationForm, rules: FormRules): TextKey[] {
  const isNeeded = (path: string): boolean => !/^(initialStock|nutrition\.|description$|labelText$|keyIds$)/.test(path)
    && (path !== 'chillDays' || values.chillMode !== 'NONE');
  const isRight = (path: string): boolean => {
    const field = path.replace('[]', '[0]');
    return (rules[path] ?? []).every((rule) => rule(valueAt(values, field), { values, path: field }) === undefined);
  };
  return Object.keys(rules).filter((path) => isNeeded(path) && !isRight(path)).flatMap((path) => CREATION_LABELS[path] ?? VISIBLE_LABELS[path] ?? []);
}

export function contentBody({ amount, unitId }: Pick<PackageForm, 'amount' | 'unitId'>):
  { amount: number | undefined; unitId: number | undefined } {
  return { amount: toApiNumber(amount) ?? undefined, unitId: unitId === '' ? undefined : Number(unitId) };
}

/** Values of fields that belong together, by path: they are filled in together or not at all. */
export type ValueBlock = Readonly<Record<string, string | boolean>>;

/** W05.1: what a suggestion fills in. The brand has no field of its own: it goes into the description (sketch W05). */
export function suggestedValues({ name, brand, productGroup, content, nutrition }: Suggestion): ValueBlock[] {
  return [
    { name },
    ...(brand === undefined ? [] : [{ description: brand }]),
    ...(productGroup === undefined ? [] : [{ productGroupId: String(productGroup.id) }]),
    ...(content === undefined ? []
      : [{ [PACKAGE.amount]: fromApiNumber(content.amount), [PACKAGE.unitId]: String(content.unit.id) }]),
    ...(nutrition === undefined ? [] : [{
      'nutrition.refAmount': fromApiNumber(nutrition.reference.amount),
      'nutrition.refUnitId': String(nutrition.reference.unit.id),
      ...Object.fromEntries(NUTRIENTS.map(({ field }) => [`nutrition.${field}`, fromApiNumber(nutrition[field])])),
    }]),
  ];
}

const NUTRIENT_PATHS = NUTRIENTS.map(({ field }) => `nutrition.${field}`);
/** The nutrition table: the values and what they refer to. */
export const NUTRITION_PATHS: readonly string[] = ['nutrition.refAmount', 'nutrition.refUnitId', ...NUTRIENT_PATHS];

/** What a suggestion can fill in, in the order of the page, with the fields of each. */
const SUGGESTED_PARTS: readonly { label: TextKey; paths: readonly string[] }[] = [
  { label: textKey('web.products.name'), paths: ['name'] },
  { label: textKey('web.products.group'), paths: ['productGroupId'] },
  { label: textKey('web.products.description'), paths: ['description'] },
  { label: textKey('web.products.nutrition.title'), paths: NUTRITION_PATHS },
  { label: textKey('web.products.barcodes.content'), paths: [PACKAGE.amount, PACKAGE.unitId] },
];

/**
 * W05.1, D34 (b): the parts of a product that are taken over from the barcode search: those with at least one value that
 * is still the one it gave (`isFound`) and is saved. A nutrition table without a value is not saved, nor its reference.
 */
export function takenOverParts(values: CreationForm, isFound: (path: string) => boolean): TextKey[] {
  const isSaved = (path: string): boolean => !path.startsWith('nutrition.')
    || NUTRIENTS.some(({ field }) => values.nutrition[field] !== '');
  return SUGGESTED_PARTS.filter(({ paths }) => paths.some((path) => isFound(path) && isSaved(path))).map(({ label }) => label);
}
