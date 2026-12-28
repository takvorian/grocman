<script setup lang="ts">
import { computed } from 'vue';
import type { Shortage, UnitAmount } from '@/api';
import { useText } from '@/shared/i18n';
import { UiButton, UiMessage } from '@/shared/ui';
import { useStockTexts } from './stockTexts';

/**
 * FM-BK-8, D58: that there is less in stock than asked for, in the numbers of the server: a line of a preview (`missing`), or
 * a shortage of a refusal. `take` offers the available amount for the line it is about, exact and in the stock unit
 * (`booking.takeAmount`).
 * Nothing is said while nothing is missing, but for what lies in other states.
 */
const props = withDefaults(defineProps<{
  /** The path of the line in the form: `lineAt(0)`; of a refusal `lineOf(shortage.field)`. */
  line: string;
  shortage: Pick<Shortage, 'available' | 'availableAsEntered' | 'inOtherStates'> & { requested?: UnitAmount; missing?: UnitAmount };
  /** It is a shortage of a refusal, which has no `missing`: what was asked for is named instead. */
  refused?: boolean;
  /** The line takes what a line before it, for one entry, leaves: `available` is that of the other entries only. */
  further?: boolean;
  /** The form has this line as it was asked about: the amount can be put there. */
  canTake?: boolean;
}>(), { refused: false, further: false, canTake: false });
const emit = defineEmits<{ take: [line: string, available: UnitAmount] }>();
const { t } = useText();
const texts = useStockTexts();
const available = computed(() => {
  const { available: exact, availableAsEntered: entered } = props.shortage;
  return entered === undefined || entered.unit.id === exact.unit.id ? texts.single(exact)
    : t('web.booking.stock.withSecond', [texts.single(exact), texts.single(entered)]);
});
const sentence = computed(() => {
  const { missing, requested } = props.shortage;
  if (missing !== undefined) {
    return props.further ? t('web.booking.shortage.missingFurther', [available.value, texts.single(missing)])
      : t('web.booking.shortage.missing', [available.value, texts.single(missing)]);
  }
  return props.refused && requested !== undefined
    ? t('web.booking.shortage.refused', [texts.single(requested), available.value]) : undefined;
});
</script>

<template>
  <div class="shortage-note">
    <template v-if="sentence !== undefined">
      <UiMessage politeness="polite">{{ sentence }}</UiMessage>
      <UiButton v-if="canTake && shortage.available.amount > 0" variant="secondary"
        :label="t('web.booking.shortage.take', [texts.single(shortage.available)])" @click="emit('take', line, shortage.available)" />
    </template>
    <p v-if="shortage.inOtherStates !== undefined">
      {{ t('web.booking.shortage.otherStates', [texts.single(shortage.inOtherStates)]) }}
    </p>
  </div>
</template>

<style scoped>
.shortage-note {
  display: flex;
  flex-direction: column;
  align-items: start;
  gap: var(--app-space-2);
}

.shortage-note:empty {
  display: none;
}

.shortage-note p {
  margin: 0;
}
</style>
