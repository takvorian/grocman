<script setup lang="ts">
import { computed } from 'vue';
import type { CorrectionPreviewLineResponse } from '@/api';
import { EffectList, useChangeTexts, useStockTexts } from '@/shared/booking/form';
import { useText } from '@/shared/i18n';

/** W03.7, D59: what a correction would do, in the words and numbers of the server's preview; `undefined`: not known yet. */
const props = defineProps<{ line: CorrectionPreviewLineResponse | undefined }>();
const { t } = useText();
const texts = useStockTexts();
const { dates } = useChangeTexts();

/** The difference as counted, and in the stock unit where that is another. */
function differenceText({ difference = 0, unit, enteredDifference, enteredUnit }: CorrectionPreviewLineResponse): string[] {
  const inStock = texts.single({ amount: Math.abs(difference), unit });
  const amount = enteredDifference === undefined || enteredUnit === undefined || enteredUnit.id === unit.id ? inStock
    : t('web.booking.stock.withSecond', [texts.single({ amount: Math.abs(enteredDifference), unit: enteredUnit }), inStock]);
  return difference === 0 ? [] : [difference > 0 ? t('web.bookings.correction.more', [amount]) : t('web.bookings.correction.less', [amount])];
}

const sentences = computed<string[]>(() => {
  const { line } = props;
  if (line?.before === undefined) {
    return [];
  }
  const { before, after, warnings } = line;
  return [
    ...(before.stockAmount === undefined || after.stockAmount === undefined || line.difference === 0 ? []
      : [t('web.bookings.correction.amount', [texts.single(before.stockAmount), texts.single(after.stockAmount)])]),
    ...differenceText(line),
    ...(warnings.includes('CLOSES_ENTRY') ? [t('web.bookings.correction.closes')] : []),
    ...dates({ ...after, ...(before.dueDate === undefined ? {} : { dueDateOld: before.dueDate }),
      ...(before.chillFrom === undefined ? {} : { chillFromOld: before.chillFrom }) }),
  ];
});
</script>

<template>
  <EffectList :sentences="sentences" :label="t('web.bookings.correction.effect')" />
</template>
