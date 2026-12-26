import type { NutritionRequest, ProductUpdateRequest } from '@/api';
import {
  decimal, maxLength, positive, required, wholeNumber, type FormRules, type Validator,
} from '@/shared/form';
import { fromApiNumber, toApiNumber } from '@/shared/format';
import { textKey, type TextKey } from '@/shared/i18n';
import { AMOUNT, DESCRIPTION_MAX_LENGTH, LABEL_TEXT_MAX_LENGTH, MAX_DAYS, NAME_MAX_LENGTH } from './limits';
import type { Product } from './productsApi';

/** FM-NU-1: the values of the nutrition table in the order of a label. */
export const NUTRIENTS = [
  { field: 'energyKcal', label: textKey('web.products.nutrition.energyKcal') },
  { field: 'fat', label: textKey('web.products.nutrition.fat') },
  { field: 'saturatedFat', label: textKey('web.products.nutrition.saturatedFat') },
  { field: 'carbohydrates', label: textKey('web.products.nutrition.carbohydrates') },
  { field: 'sugar', label: textKey('web.products.nutrition.sugar') },
  { field: 'fibre', label: textKey('web.products.nutrition.fibre') },
  { field: 'protein', label: textKey('web.products.nutrition.protein') },
  { field: 'salt', label: textKey('web.products.nutrition.salt') },
] as const satisfies readonly { field: keyof NutritionRequest; label: TextKey }[];
export type Nutrient = (typeof NUTRIENTS)[number]['field'];

/** FM-NU: canonical decimals; empty means unknown. */
export type NutritionForm = Record<Nutrient | 'refAmount' | 'refUnitId', string>;

/** The shelf lives in days (D35: none of them for a product that never expires). */
export const DUE_DAYS = [
  { field: 'defaultDueDays', label: textKey('web.products.shelfLife.defaultDueDays') },
  { field: 'dueDaysAfterOpen', label: textKey('web.products.shelfLife.dueDaysAfterOpen') },
  { field: 'dueDaysAfterFreezing', label: textKey('web.products.shelfLife.dueDaysAfterFreezing') },
  { field: 'dueDaysAfterThawing', label: textKey('web.products.shelfLife.dueDaysAfterThawing') },
] as const satisfies readonly { field: keyof ProductUpdateRequest; label: TextKey }[];
type DueDays = (typeof DUE_DAYS)[number]['field'];

/** The fields that hold the id of another record; empty for none. */
export const REFERENCE_FIELDS = [
  'productGroupId', 'parentProductId', 'stockUnitId', 'purchaseUnitId', 'consumeUnitId', 'defaultStoreId',
  'defaultContainerTypeId', 'defaultLocationId', 'consumeLocationId', 'nutrition.refUnitId',
] as const;
export type ReferenceField = (typeof REFERENCE_FIELDS)[number];

/**
 * W04.2: the values of a product as its form edits them. `kind` and `labelText` have no field in it (the label text
 * is edited in the tab "QR code", W04.8): they are kept, because saving replaces every property.
 */
export interface ProductForm extends Record<Exclude<ReferenceField, 'nutrition.refUnitId'> | DueDays, string> {
  name: string;
  kind: Product['kind'];
  description: string;
  labelText: string;
  keyIds: string[];
  active: boolean;
  stockTracked: boolean;
  checkStockInRecipes: boolean;
  freezable: boolean;
  minStockAmount: string;
  quickConsumeAmount: string;
  tareWeight: string;
  openedCountsAsMissing: boolean;
  moveOnOpen: boolean;
  dueType: Product['dueType'];
  neverExpires: boolean;
  chillMode: Product['chillMode'];
  chillDays: string;
  nutrition: NutritionForm;
}

const NO_NUTRITION: NutritionForm = {
  refAmount: '', refUnitId: '', energyKcal: '', fat: '', saturatedFat: '', carbohydrates: '', sugar: '', fibre: '',
  protein: '', salt: '',
};

/** An empty product as the server would create it from a name alone (`ProductCreateRequest`). */
export const NEW_PRODUCT: ProductForm = {
  name: '', kind: 'FOOD', description: '', labelText: '', productGroupId: '', parentProductId: '', keyIds: [],
  active: true, stockTracked: true, checkStockInRecipes: true, freezable: true, stockUnitId: '', purchaseUnitId: '',
  consumeUnitId: '', minStockAmount: '', quickConsumeAmount: '', defaultStoreId: '', defaultContainerTypeId: '',
  tareWeight: '', openedCountsAsMissing: false, defaultLocationId: '', consumeLocationId: '', moveOnOpen: false,
  dueType: 'BEST_BEFORE', neverExpires: false, defaultDueDays: '', dueDaysAfterOpen: '', dueDaysAfterFreezing: '',
  dueDaysAfterThawing: '', chillMode: 'NONE', chillDays: '', nutrition: NO_NUTRITION,
};

/** Which records a choice of the form may name now (`useProductChoices`). */
export interface Availability {
  isAvailable(field: ReferenceField, id: string): boolean;
  areTagsAvailable(ids: readonly string[]): boolean;
}

/** D35: a chill mode counted from the due date needs one. */
const chillModeFits: Validator = (value, { values }) => ((values as ProductForm).neverExpires
  && value === 'DAYS_BEFORE_DUE' ? { code: 'NEVER_EXPIRES', key: textKey('web.products.shelfLife.chillNeedsDueDate') }
  : undefined);

export function productRules(availability: () => Availability | undefined): FormRules {
  const available = (field: ReferenceField): Validator => (value) =>
    (value === '' || (availability()?.isAvailable(field, String(value)) ?? true) ? undefined
      : { code: 'REFERENCE_UNAVAILABLE', key: textKey('web.products.choice.unavailable') });
  const amount = decimal({ ...AMOUNT, min: 0 });
  const days = [wholeNumber({ min: 0, max: MAX_DAYS })];
  return {
    ...Object.fromEntries(REFERENCE_FIELDS.map((field) => [field, [available(field)]])),
    ...Object.fromEntries(DUE_DAYS.map(({ field }) => [field, days])),
    ...Object.fromEntries(NUTRIENTS.map(({ field }) => [`nutrition.${field}`, [amount]])),
    name: [required(), maxLength(NAME_MAX_LENGTH)],
    description: [maxLength(DESCRIPTION_MAX_LENGTH)],
    labelText: [maxLength(LABEL_TEXT_MAX_LENGTH)],
    keyIds: [(value) => ((availability()?.areTagsAvailable(value as string[]) ?? true) ? undefined
      : { code: 'REFERENCE_UNAVAILABLE', key: textKey('web.products.tags.unavailable') })],
    stockUnitId: [required(), available('stockUnitId')],
    minStockAmount: [amount],
    quickConsumeAmount: [decimal(AMOUNT), positive(textKey('web.products.amountPositive'))],
    tareWeight: [amount],
    chillMode: [chillModeFits],
    chillDays: [required(), ...days],
    'nutrition.refAmount': [decimal(AMOUNT), positive(textKey('web.products.amountPositive'))],
  };
}

/** The labels of the fields the form may hide, and of a single tag the server refuses. */
export const PRODUCT_LABELS: Readonly<Record<string, TextKey>> = {
  'keyIds[]': textKey('web.products.tags.label'),
  labelText: textKey('web.products.labelText'),
  minStockAmount: textKey('web.products.minStock'),
  chillDays: textKey('web.products.shelfLife.chillDays'),
  ...Object.fromEntries(DUE_DAYS.map(({ field, label }) => [field, label])),
};

const idOf = (record: { id: number } | undefined): string => (record === undefined ? '' : String(record.id));

export function nutritionValues(nutrition: Product['nutrition']): NutritionForm {
  return nutrition === undefined ? { ...NO_NUTRITION } : {
    refAmount: fromApiNumber(nutrition.refAmount), refUnitId: idOf(nutrition.refUnit),
    ...Object.fromEntries(NUTRIENTS.map(({ field }) => [field, fromApiNumber(nutrition[field])])) as
      Record<Nutrient, string>,
  };
}

export function productValues(product: Product): ProductForm {
  return {
    name: product.name, kind: product.kind, description: product.description ?? '', labelText: product.labelText ?? '',
    productGroupId: idOf(product.productGroup), parentProductId: idOf(product.parentProduct),
    keyIds: product.keys.map(({ id }) => String(id)), active: product.active, stockTracked: product.stockTracked,
    checkStockInRecipes: product.checkStockInRecipes, freezable: product.freezable,
    stockUnitId: idOf(product.stockUnit), purchaseUnitId: idOf(product.purchaseUnit),
    consumeUnitId: idOf(product.consumeUnit), minStockAmount: fromApiNumber(product.minStockAmount),
    quickConsumeAmount: fromApiNumber(product.quickConsumeAmount), defaultStoreId: idOf(product.defaultStore),
    defaultContainerTypeId: idOf(product.defaultContainerType), tareWeight: fromApiNumber(product.tareWeight),
    openedCountsAsMissing: product.openedCountsAsMissing, defaultLocationId: idOf(product.defaultLocation),
    consumeLocationId: idOf(product.consumeLocation), moveOnOpen: product.moveOnOpen, dueType: product.dueType,
    neverExpires: product.neverExpires, defaultDueDays: fromApiNumber(product.defaultDueDays),
    dueDaysAfterOpen: fromApiNumber(product.dueDaysAfterOpen),
    dueDaysAfterFreezing: fromApiNumber(product.dueDaysAfterFreezing),
    dueDaysAfterThawing: fromApiNumber(product.dueDaysAfterThawing), chillMode: product.chillMode,
    chillDays: fromApiNumber(product.chillDays), nutrition: nutritionValues(product.nutrition),
  };
}

/** W04.7: the values of a copy: a name of its own, and no label text, so that its label shows that name (W04.8). */
export function copyValues(source: Product, nameOf: (name: string) => string): ProductForm {
  return { ...productValues(source), name: copyName(source.name, nameOf), labelText: '' };
}

/** `nameOf` adds the "(copy)" of the language; a long name of the source is shortened so that the result is valid. */
function copyName(source: string, nameOf: (name: string) => string): string {
  const characters = Array.from(source);
  while (characters.length > 0 && nameOf(characters.join('').trimEnd()).length > NAME_MAX_LENGTH) {
    characters.pop();
  }
  return nameOf(characters.join('').trimEnd());
}

const idIn = (value: string): number | undefined => (value === '' ? undefined : Number(value));
const numberIn = (value: string): number | undefined => toApiNumber(value) ?? undefined;
const textIn = (value: string): string | undefined => value.trim() || undefined;

/** FM-NU-1: a reference without any value is no table; a missing reference amount or unit gets the server's (FM-NU-2). */
function nutritionBody(form: NutritionForm): NutritionRequest | undefined {
  return NUTRIENTS.every(({ field }) => form[field] === '') ? undefined : {
    refAmount: numberIn(form.refAmount), refUnitId: idIn(form.refUnitId),
    ...Object.fromEntries(NUTRIENTS.map(({ field }) => [field, numberIn(form[field])])),
  };
}

/** The request of the values; what the page hides (days without a due date, no stock, no chilling) is left out. */
export function productBody(form: ProductForm): Omit<ProductUpdateRequest, 'version'> {
  const days = (value: string): number | undefined => (form.neverExpires ? undefined : numberIn(value));
  return {
    name: form.name.trim(), kind: form.kind, description: textIn(form.description), labelText: textIn(form.labelText),
    productGroupId: idIn(form.productGroupId), parentProductId: idIn(form.parentProductId),
    keyIds: form.keyIds.map(Number), active: form.active, stockTracked: form.stockTracked,
    checkStockInRecipes: form.checkStockInRecipes, freezable: form.freezable, stockUnitId: Number(form.stockUnitId),
    purchaseUnitId: idIn(form.purchaseUnitId), consumeUnitId: idIn(form.consumeUnitId),
    minStockAmount: form.stockTracked ? numberIn(form.minStockAmount) : undefined,
    quickConsumeAmount: numberIn(form.quickConsumeAmount), defaultStoreId: idIn(form.defaultStoreId),
    defaultContainerTypeId: idIn(form.defaultContainerTypeId), tareWeight: numberIn(form.tareWeight),
    openedCountsAsMissing: form.openedCountsAsMissing, defaultLocationId: idIn(form.defaultLocationId),
    consumeLocationId: idIn(form.consumeLocationId), moveOnOpen: form.moveOnOpen, dueType: form.dueType,
    neverExpires: form.neverExpires, defaultDueDays: days(form.defaultDueDays),
    dueDaysAfterOpen: days(form.dueDaysAfterOpen), dueDaysAfterFreezing: days(form.dueDaysAfterFreezing),
    dueDaysAfterThawing: days(form.dueDaysAfterThawing), chillMode: form.chillMode,
    chillDays: form.chillMode === 'NONE' ? undefined : numberIn(form.chillDays), nutrition: nutritionBody(form.nutrition),
  };
}
