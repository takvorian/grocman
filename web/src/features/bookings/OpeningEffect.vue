<script setup lang="ts">
import { computed } from 'vue';
import type { DivisionPreviewLineResponse } from '@/api';
import { EffectList, useChangeTexts, useStockTexts } from '@/shared/booking/form';
import { useText } from '@/shared/i18n';

/** W19.4, FM-BK-10: what an opening would do, in the words and numbers of the server's preview; `undefined`: not known yet. */
const props = defineProps<{ line: DivisionPreviewLineResponse | undefined }>();
const { t } = useText();
const texts = useStockTexts();
const { changes } = useChangeTexts();

const sentences = computed<string[]>(() => {
  const { parts: [opened], rest } = props.line ?? { parts: [] };
  return opened === undefined ? [] : [
    rest === undefined ? t('web.bookings.opening.effectWhole', [texts.amount(opened.stockAmount)])
      : t('web.bookings.opening.effectPart', [texts.amount(opened.stockAmount), texts.amount(rest.stockAmount)]),
    ...changes(opened),
  ];
});
</script>

<template>
  <EffectList :sentences="sentences" :label="t('web.bookings.opening.effect')" />
</template>
