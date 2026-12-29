<script setup lang="ts">
import { computed, useId } from 'vue';
import { usePageAccess } from '@/app/navigation/pageAccess';
import { JOURNAL_ROUTE, journalOf } from '@/shared/booking/reversal';
import type { Reading } from '@/shared/composables/useReading';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { ReferenceFailure } from '@/shared/record';
import { useStockTexts } from '@/shared/stock/stockTexts';
import { useValueKnown } from '@/shared/stock/valueKnown';
import type { ProductFigures } from './productFigures';
import type { Product } from './productsApi';
import ProductSection from './ProductSection.vue';
import { ProductTabName } from './routeNames';

/**
 * W04.2, D73: what the server says of the stock, the prices and the usage of the product; nothing is calculated here,
 * and what the server could not compute is said as such. Read by the page apart from the product: neither its
 * loading nor its failure touches the form.
 */
const props = defineProps<{ product: Product; reading: Reading<ProductFigures> }>();
const { t } = useText();
const format = useFormat();
const texts = useStockTexts();
const valueKnown = useValueKnown();
const access = usePageAccess();
const figuresId = useId();

type Figures = ProductFigures;
type Usage = Figures['usage']['consumption'];
interface Figure {
  name: string;
  value: string;
  details?: string[];
}

const isDish = computed(() => props.product.kind === 'DISH');

function stock({ stock: { stockAmount, amountsByState } }: Figures): Figure {
  const hasStates = amountsByState.some(({ state }) => state !== undefined);
  return { name: t('web.products.figures.stock'), value: texts.amount(stockAmount),
    details: hasStates ? amountsByState.map(({ state, stockAmount: part }) =>
      t('web.stock.ofWhich', [texts.single(part),
      state?.name ?? t('web.products.figures.withoutState')])) : [] };
}

/** W04.2, FM-S-5: with how far the value is known, in the words of the stock page. A dish has no prices (FM-PR-8). */
function worth({ stockFigures }: Figures): Figure {
  return { name: t('web.stock.totals.value'), 
    value: stockFigures.value === undefined ? t('web.products.figures.average.none') : format.price(stockFigures.value),
    details: valueKnown(stockFigures) };
}

/**
 * D46: a price too small to be told apart is said as the server puts it: in a larger unit (`readable`), never calculated here.
 */
function averagePrice(average: NonNullable<Figures['averagePrice']>): Figure {
  const { from, to } = average;
  const { price, unit, count } = average.readable ?? average;
  const notComparable = average.count + average.notComparable - count; // the larger unit can show prices the stock unit cannot
  const period = from === undefined ? t('web.products.figures.average.until', [format.date(to)])
    : t('web.products.figures.average.period', [format.date(from), format.date(to)]);
  return {
    name: t('web.products.figures.average.name'),
    value: price === undefined ? t('web.products.figures.average.none')
      : t('web.products.figures.average.perUnit', [format.price(price), unit.name]),
    details: [price === undefined ? period : t('web.products.figures.average.of', [format.number(count), period]),
      ...(notComparable === 0 ? []
        : [t('web.products.figures.average.notComparable', [format.number(notComparable)])])],
  };
}

function lastPurchase(last: Figures['lastPurchase']): Figure {
  const name = t('web.products.figures.last.name');
  if (last === undefined) {
    return { name, value: t('web.products.figures.last.never') };
  }
  const { amount, date, price, store } = last;
  return { name, value: t('web.products.figures.last.value', [format.date(date), texts.single(amount)]),
    details: [...(price !== undefined ? [t('web.products.figures.last.price', [format.price(price)])]
      : isDish.value ? [] : [t('web.products.figures.last.withoutPrice')]),
      ...(store === undefined ? [] : [t('web.products.figures.last.store', [store.name])])] };
}

/** What does not convert to the stock unit stands apart; without anything converted there is no sum, which is not 0. */
function used(name: string, { amount, notConverted }: Usage): Figure {
  const apart = notConverted.map((part) => t('web.products.figures.usage.notConverted', [texts.single(part)]));
  return amount === undefined ? { name, value: t('web.products.figures.usage.unknown'), details: apart }
    : { name, value: texts.single(amount), details: apart };
}

/**
 * What a product cannot have is left out, what it could have and has not is said. A dish has no prices (FM-PR-8), and
 * it is cooked, not bought (FM-CK-9): that it was "never bought" would be as little news as that its price is not
 * known. One that was bought all the same, which the server allows, says so, without a word about its price.
 */
const figures = computed<Figure[]>(() => {
  const read = props.reading.value.value;
  return read === undefined ? [] : [
    stock(read),
    { name: t('web.products.figures.opened'), value: texts.single(read.stockFigures.openedAmount) },
    ...(isDish.value ? [] : [worth(read)]),
    ...(read.averagePrice === undefined || isDish.value ? [] : [averagePrice(read.averagePrice)]),
    ...(read.lastPurchase === undefined && isDish.value ? [] : [lastPurchase(read.lastPurchase)]),
    used(t('web.products.figures.usage.consumption'), read.usage.consumption),
    used(t('web.products.figures.usage.spoilage'), read.usage.spoilage),
  ];
});
const usagePeriod = computed(() => {
  const usage = props.reading.value.value?.usage;
  return usage === undefined ? undefined
    : t('web.products.figures.usage.period', [format.date(usage.from), format.date(usage.to)]);
});
const lastBooking = computed(() => {
  const id = props.reading.value.value?.lastPurchase?.transactionId;
  return id === undefined || !access.leadsTo(JOURNAL_ROUTE) ? undefined : journalOf(id);
});
</script>

<template>
  <ProductSection :title="t('web.products.figures.title')">
    <ReferenceFailure :list="reading" :text="t('web.products.figures.failed')" :next-field="figuresId" />
    <p v-if="figures.length === 0 && !reading.failed.value"
      class="product-figures__muted">{{ t('web.products.figures.loading') }}</p>
    <div v-else-if="figures.length > 0" :id="figuresId" tabindex="-1">
      <dl class="product-figures">
        <div v-for="{ name, value, details } in figures" :key="name">
          <dt>{{ name }}</dt>
          <dd class="product-figures__value">{{ value }}</dd>
          <dd v-for="detail in details" :key="detail" class="product-figures__muted">{{ detail }}</dd>
        </div>
      </dl>
      <p v-if="usagePeriod !== undefined" class="product-figures__muted">{{ usagePeriod }}</p>
      <p v-if="product.usage.children > 0"
        class="product-figures__muted">{{ t('web.products.figures.withoutChildren') }}</p>
      <ul class="product-figures__links">
        <li><RouterLink
          :to="{ query: { tab: ProductTabName.STOCK } }">{{ t('web.products.figures.toStock') }}</RouterLink></li>
        <li v-if="lastBooking !== undefined"><RouterLink
          :to="lastBooking">{{ t('web.products.figures.last.booking') }}</RouterLink></li>
      </ul>
    </div>
  </ProductSection>
</template>

<style scoped>
.product-figures {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 11rem), 1fr));
  gap: var(--app-space-3);
  margin: 0;
}

.product-figures dt,
.product-figures__muted {
  margin: 0;
  font-size: 0.875rem;
  color: var(--app-text-muted);
}

.product-figures dd {
  margin: 0;
  overflow-wrap: anywhere;
}

.product-figures__value {
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}

.product-figures + .product-figures__muted,
.product-figures__links {
  margin-top: var(--app-space-3);
}

.product-figures__links {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-1) var(--app-space-4);
  padding: 0;
  margin-bottom: 0;
  list-style: none;
}
</style>
