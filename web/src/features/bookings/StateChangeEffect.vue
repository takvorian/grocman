<script setup lang="ts">
import { computed } from 'vue';
import type { StateChangePreviewLineResponse } from '@/api';
import { EffectList, useChangeTexts, useStockTexts } from '@/shared/booking/form';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { UiMessage } from '@/shared/ui';

/** W20.4, FM-ST-4: what a state change would do, in the words and numbers of the server's preview; `undefined`: not known yet. */
const props = defineProps<{
  line: StateChangePreviewLineResponse | undefined;
  /** The entry is opened now; what comes out never is. */
  opened: boolean;
}>();
const { t } = useText();
const format = useFormat();
const texts = useStockTexts();
const { changes } = useChangeTexts();

/** Without a price: said by the message. */
function valueText({ value, pricePerUnit, stockAmount: { unit } }: StateChangePreviewLineResponse['result']): string[] {
  return value === undefined ? [] : [pricePerUnit === undefined ? t('web.bookings.stateChange.value', [format.price(value)])
    : t('web.bookings.stateChange.valueAndPrice', [format.price(value), format.price(pricePerUnit), unit.abbreviation])];
}

const sentences = computed<string[]>(() => {
  if (props.line === undefined) {
    return [];
  }
  const { takenAmount, stateTo, result, rest } = props.line;
  const [taken, comesOut] = [texts.amount(takenAmount), texts.amount(result.stockAmount)];
  return [
    rest === undefined ? t('web.bookings.stateChange.effectWhole', [taken, comesOut, stateTo.name])
      : t('web.bookings.stateChange.effectPart', [taken, comesOut, stateTo.name]),
    ...(rest === undefined ? [] : [t('web.bookings.stateChange.rest', [texts.amount(rest.stockAmount), rest.location.name])]),
    // FM-ST-4: the value goes along, whatever the amount that comes out
    ...valueText(result),
    ...changes(result),
    ...(props.opened ? [t('web.bookings.stateChange.unopened')] : []),
  ];
});
</script>

<template>
  <UiMessage v-if="line?.priceMissing === true" tone="info" politeness="polite">{{ t('web.bookings.stateChange.priceMissing') }}</UiMessage>
  <EffectList :sentences="sentences" :label="t('web.bookings.stateChange.effect')" />
</template>
