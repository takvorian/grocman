import { useFormat } from '@/shared/format';
import { enumKey, useText } from '@/shared/i18n';
import { DUE_DAYS, NUTRIENTS } from './productForm';
import type { Product } from './productsApi';

export interface Fact {
  label: string;
  value: string;
}

export interface FactGroup {
  title: string;
  facts: Fact[];
  /** The nutrition table: its values per stock unit stand below it. */
  isNutrition?: boolean;
}

/** W04.2, Q-SEC-7: the master data as text for a user who may not change them; what is not set is left out. */
export function useProductFacts(): (product: Product) => FactGroup[] {
  const { t } = useText();
  const format = useFormat();
  const yesNo = (value: boolean): string => (value ? t('web.list.yes') : t('web.list.no'));
  const fact = (label: string, value: string | undefined): Fact[] => (value === undefined ? [] : [{ label, value }]);

  function general(product: Product): Fact[] {
    return [
      ...fact(t('web.products.name'), product.name),
      ...fact(t('web.products.group'), product.productGroup?.name),
      ...fact(t('web.products.parent'), product.parentProduct?.name),
      ...fact(t('web.products.description'), product.description),
      ...fact(t('web.products.active'), yesNo(product.active)),
      ...fact(t('web.products.stockTracked'), yesNo(product.stockTracked)),
      ...fact(t('web.products.checkStockInRecipes'), yesNo(product.checkStockInRecipes)),
      ...fact(t('web.products.freezable'), yesNo(product.freezable)),
      ...fact(t('web.products.createdAt'), format.dateTime(product.createdAt)),
    ];
  }

  function amounts(product: Product): Fact[] {
    const inStockUnit = (amount: number | undefined): string | undefined => (amount === undefined ? undefined
      : format.amount(amount, product.stockUnit.abbreviation));
    return [
      ...fact(t('web.products.amounts.stockUnit'), product.stockUnit.name),
      ...fact(t('web.products.amounts.purchaseUnit'), product.purchaseUnit?.name),
      ...fact(t('web.products.amounts.consumeUnit'), product.consumeUnit?.name),
      ...fact(t('web.products.minStock'), inStockUnit(product.minStockAmount)),
      ...fact(t('web.products.amounts.openedCountsAsMissing'), yesNo(product.openedCountsAsMissing)),
      ...fact(t('web.products.amounts.quickConsume'), inStockUnit(product.quickConsumeAmount)),
      ...fact(t('web.products.store'), product.defaultStore?.name),
      ...fact(t('web.products.amounts.containerType'), product.defaultContainerType?.name),
      ...fact(t('web.products.amounts.tareWeight'),
        product.tareWeight === undefined ? undefined : format.number(product.tareWeight, 4)),
    ];
  }

  function storage(product: Product): Fact[] {
    return [
      ...fact(t('web.products.storage.defaultLocation'), product.defaultLocation?.name),
      ...fact(t('web.products.storage.consumeLocation'), product.consumeLocation?.name),
      ...fact(t('web.products.storage.moveOnOpen'), yesNo(product.moveOnOpen)),
    ];
  }

  function shelfLife(product: Product): Fact[] {
    const days = (value: number | undefined): string | undefined => (value === undefined ? undefined : format.number(value));
    return [
      ...fact(t('web.products.shelfLife.dueType'), t(enumKey('DueType', product.dueType))),
      ...fact(t('web.products.shelfLife.neverExpires'), yesNo(product.neverExpires)),
      ...DUE_DAYS.flatMap(({ field, label }) => fact(t(label), days(product[field]))),
      ...fact(t('web.products.shelfLife.chillMode'), t(enumKey('ChillMode', product.chillMode))),
      ...fact(t('web.products.shelfLife.chillDays'), days(product.chillDays)),
    ];
  }

  function nutrition({ nutrition: table }: Product): Fact[] {
    return table === undefined || NUTRIENTS.every(({ field }) => table[field] === undefined) ? [] : [
      ...fact(t('web.products.nutrition.reference'), format.amount(table.refAmount, table.refUnit.abbreviation)),
      ...NUTRIENTS.flatMap(({ field, label }) => fact(t(label),
        table[field] === undefined ? undefined : format.number(table[field], 4))),
      ...fact(t('web.products.nutrition.energyKjLabel'),
        table.energyKj === undefined ? undefined : format.number(table.energyKj)),
    ];
  }

  return (product) => [
    { title: t('web.products.general.title'), facts: general(product) },
    { title: t('web.products.amounts.title'), facts: amounts(product) },
    { title: t('web.products.storage.title'), facts: storage(product) },
    { title: t('web.products.shelfLife.title'), facts: shelfLife(product) },
    { title: t('web.products.nutrition.title'), facts: nutrition(product), isNutrition: true },
  ].filter(({ facts }) => facts.length > 0);
}
