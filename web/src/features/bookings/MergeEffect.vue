<script setup lang="ts">
import { computed } from 'vue';
import type { MergePreviewResponse, StockEntryResponse } from '@/api';
import { EffectList, useChangeTexts, useStockTexts } from '@/shared/booking/form';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { UiMessage } from '@/shared/ui';

/** W20.3, FM-BK-14, D61: what a merge would do, in the words and numbers of the server's preview; `undefined`: not known yet. */
const props = defineProps<{
  preview: MergePreviewResponse | undefined;
  /** The entries that are merged, as they are now. */
  entries: readonly StockEntryResponse[];
}>();
const { t } = useText();
const format = useFormat();
const texts = useStockTexts();
const { changes } = useChangeTexts();

const nameOf = (entry: StockEntryResponse): string => t('web.bookings.merge.entry', [texts.place(entry), texts.amount(entry.stockAmount)]);
const namesOf = (entries: readonly StockEntryResponse[]): string => entries.map(nameOf).join('; ');
const target = computed(() => props.entries.find(({ id }) => id === props.preview?.targetEntryId));

/** D61 (e): a share without a price takes the price from all of it; what has none is named, for only the user can do something about it. */
const unpriced = computed(() => (props.preview?.result.priceMissing === true ? props.entries.filter(({ value }) => value === undefined) : []));

/** Without a price where others have one: said by the warning. */
function valueText({ value, pricePerUnit, priceMissing, stockAmount: { unit } }: MergePreviewResponse['result']): string | undefined {
  return value === undefined ? (priceMissing ? undefined : t('web.bookings.merge.noValue')) : pricePerUnit === undefined ? t('web.bookings.spoilage.value', [format.price(value)])
    : t('web.bookings.merge.value', [format.price(value), format.price(pricePerUnit), unit.abbreviation]);
}

/** FM-CT-4: what comes from the target alone. */
function containerText({ containerType, tareWeight }: MergePreviewResponse['result']): string {
  const container = [containerType?.name, tareWeight === undefined ? undefined : t('web.bookings.merge.tare', [format.number(tareWeight)])]
    .filter((part) => part !== undefined).join(', ');
  return container === '' ? t('web.bookings.merge.noContainer') : t('web.bookings.merge.container', [container]);
}

const sentences = computed<string[]>(() => {
  const { preview, entries } = props;
  if (preview === undefined || target.value === undefined) {
    return [];
  }
  const { result, targetEntryId } = preview;
  const before = target.value;
  const isLost = (property: 'store' | 'productBarcodeId'): boolean => result[property] === undefined && entries.some((entry) => entry[property] !== undefined);
  return [
    t('web.bookings.merge.becomes', [texts.amount(result.stockAmount)]),
    valueText(result),
    ...changes({ locationFrom: before.location, location: result.location, freezing: result.freezing, thawing: result.thawing, dueDateOld: before.dueDate,
      dueDate: result.dueDate, chillFromOld: before.chillFrom, chillFrom: result.chillFrom }),
    result.opened && !before.opened ? t('web.bookings.merge.opened') : undefined,
    result.purchasedOn === undefined || result.purchasedOn === before.purchasedOn ? undefined
      : t('web.bookings.merge.purchasedOn', [format.date(result.purchasedOn)]),
    containerText(result),
    entries.some(({ id, note }) => id !== targetEntryId && note !== undefined) ? t('web.bookings.merge.notes') : undefined,
    isLost('store') ? t('web.bookings.merge.withoutStore') : undefined,
    isLost('productBarcodeId') ? t('web.bookings.merge.withoutBarcode') : undefined,
    t('web.bookings.merge.closes', [namesOf(entries.filter(({ id }) => id !== targetEntryId))]),
  ].filter((sentence) => sentence !== undefined);
});
</script>

<template>
  <UiMessage v-if="unpriced.length > 0" politeness="polite">{{ t('web.bookings.merge.priceMissing', [namesOf(unpriced)]) }}</UiMessage>
  <EffectList :sentences="sentences" :label="t('web.bookings.merge.effect')" />
</template>
