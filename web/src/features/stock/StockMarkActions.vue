<script setup lang="ts">
import { computed } from 'vue';
import { BOOKING_KINDS } from '@/shared/booking';
import { useText } from '@/shared/i18n';
import { UiButton } from '@/shared/ui';
import type { LabelPrinting } from './labelPrinting';
import type { StockActions } from './stockActions';
import { isUnmergeable, mergeableOf, productsOf, type StockLine } from './stockLines';

/** W03.4, W03.8: what can be done with the marked lines: merging entries that fit together, and printing labels. */
const props = defineProps<{ marked: readonly StockLine[]; actions: StockActions; labels: LabelPrinting }>();
const { t } = useText();

const mergeable = computed(() => (props.actions.offers('merge') ? mergeableOf(props.marked) : []));
/** W20.3: said rather than leaving the user to look for the button. */
const canMerge = computed(() => props.actions.offers('merge'));
const isRefused = computed(() => canMerge.value && isUnmergeable(props.marked));
/** With entries of several products or states marked, each button says which of them it merges. */
const mergeButtons = computed(() => mergeable.value.map((group) => {
  const state = group.entries[0]?.entry.state;
  const { name } = group.row.product;
  return { group, key: `${group.row.product.id}/${state?.id ?? ''}`,
    label: t('web.stock.mergeOf', [t(BOOKING_KINDS.merge.label), state === undefined ? name
      : t('web.stock.inState', [name, state.name])]) };
}));
</script>

<template>
  <UiButton v-for="{ group, key, label } in mergeButtons" :key="key" variant="secondary" :icon="BOOKING_KINDS.merge.icon"
    :label="label" :blocked="labels.busy.value" @click="actions.merge(group)" />
  <span v-if="canMerge" aria-live="polite"><template v-if="isRefused">{{ t('web.stock.mergeImpossible') }}</template></span>
  <UiButton v-if="labels.permitted.value" variant="secondary" :label="t('web.stock.labels.print')"
    :busy="labels.busy.value" @click="labels.print(productsOf(marked))" />
</template>
