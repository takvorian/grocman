<script setup lang="ts">
import { computed } from 'vue';
import type { DivisionPreviewLineResponse, LocationResponse } from '@/api';
import { EffectList, useChangeTexts, useStockTexts } from '@/shared/booking/form';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';

/** W20.1, FM-BK-11, FM-CH-3: what a transfer would do, in the words and numbers of the server's preview; `undefined`: not known yet. */
const props = defineProps<{
  line: DivisionPreviewLineResponse | undefined;
  /** What the target is; unknown until the locations have been read. */
  targetType: LocationResponse['type'] | undefined;
}>();
const { t } = useText();
const format = useFormat();
const texts = useStockTexts();
const { changes } = useChangeTexts();

/** FM-CH-3: "to be chilled" follows from the place alone; it is named only for stock that has a day to chill from. */
function chilling(chillFrom: string | undefined): string[] {
  if (chillFrom === undefined || props.targetType === undefined) {
    return [];
  }
  return [props.targetType === 'NORMAL' ? t('web.bookings.transfer.chillApplies', [format.date(chillFrom)])
    : t('web.bookings.transfer.chilledThere')];
}

const sentences = computed<string[]>(() => {
  const { parts: [moved], rest } = props.line ?? { parts: [] };
  return moved === undefined ? [] : [
    rest === undefined ? t('web.bookings.transfer.effectWhole', [texts.amount(moved.stockAmount)])
      : t('web.bookings.transfer.effectPart', [texts.amount(moved.stockAmount), texts.amount(rest.stockAmount), rest.location.name]),
    ...changes(moved), ...chilling(moved.chillFrom),
  ];
});
</script>

<template>
  <EffectList :sentences="sentences" :label="t('web.bookings.transfer.effect')" />
</template>
