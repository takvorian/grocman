<script setup lang="ts">
import { computed } from 'vue';
import { useText } from '@/shared/i18n';
import { UiRadioGroup, type FieldMessage } from '@/shared/ui';
import type { EntryOption } from './entries';
import { useStockTexts, type DueType } from './stockTexts';

/**
 * W19.2, W19.3, FM-S-4: the choice of a stock entry, each with all that tells it apart (place, state, opened, purchase, amount
 * with its second unit, due date) and, from a preview, what is taken from it and what stays. Binds like a field:
 * `v-bind="form.bind('lines[0].stockEntryId')"`, the value is the id as text. `suggestion` adds a first choice with the value
 * `''`: the server chooses. The order is that of `options`.
 */
const props = withDefaults(defineProps<{
  id: string;
  label: string;
  options: readonly EntryOption[];
  suggestion?: string;
  /** What would be taken is that of an input before (`preview.outdated`): it is not shown until it is known again. */
  outdated?: boolean;
  /** What the due date of the product means; unknown until its details are read. */
  dueType?: DueType | undefined;
  errors?: readonly FieldMessage[];
  required?: boolean;
}>(), { suggestion: undefined, outdated: false, dueType: undefined, errors: () => [], required: false });
const emit = defineEmits<{ blur: [] }>();
const chosen = defineModel<string>({ required: true });
const { t } = useText();
const texts = useStockTexts();

interface Choice {
  readonly value: string;
  readonly of?: EntryOption;
}
const choices = computed<Choice[]>(() => [...(props.suggestion === undefined ? [] : [{ value: '' }]),
  ...props.options.map((of) => ({ value: String(of.entry.id), of }))]);
const expired = computed(() => (props.dueType === 'USE_BY' ? t('web.booking.stock.pastUseBy') : t('web.booking.stock.pastDate')));
</script>

<template>
  <UiRadioGroup :id="id" v-model="chosen" :label="label" :options="choices" :errors="errors" :required="required"
    @blur="emit('blur')">
    <template #option="{ option: { of } }">
      <template v-if="of === undefined">{{ suggestion }}</template>
      <span v-else class="entry-choice">
        <span class="entry-choice__place">{{ texts.place(of.entry) }}</span>{{ ' ' }}
        <span class="entry-choice__amount">{{ texts.amount(of.entry.stockAmount) }}</span>{{ ' ' }}
        <span class="entry-choice__due">{{ texts.due(of.entry) }}<strong v-if="texts.isExpired(of.entry)"
          class="entry-choice__expired">{{ ' ' }}{{ expired }}</strong></span>{{ ' ' }}
        <span v-if="of.taken !== undefined && of.rest !== undefined" class="entry-choice__taken">
          {{ outdated ? t('web.booking.entry.updating') : t('web.booking.entry.taken', [texts.single(of.taken), texts.single(of.rest)]) }}</span>
      </span>
    </template>
  </UiRadioGroup>
</template>

<style scoped>
.entry-choice {
  display: flex;
  flex-wrap: wrap;
  gap: 0 var(--app-space-3);
}

.entry-choice__place {
  flex: 1 1 12rem;
  overflow-wrap: anywhere;
}

.entry-choice__amount {
  font-weight: 600;
}

.entry-choice__expired {
  color: var(--app-danger);
}

.entry-choice__taken {
  flex: 1 1 100%;
  font-size: 0.875rem;
}
</style>
