<script setup lang="ts">
import { computed } from 'vue';
import { useText } from '@/shared/i18n';
import { ReferenceFailure } from '@/shared/record';
import { UiMessage } from '@/shared/ui';
import type { FollowedEntry } from './entryBooking';
import { useStockTexts, type DueType } from './stockTexts';

/**
 * W03.7: the entry a form is about (`useStockEntry`), with all that tells it apart, as it is now; and that it has been used up or
 * is gone, when the form opens or while it is open.
 */
const props = defineProps<{
  entry: FollowedEntry;
  /** What the due date of the product means; unknown until its details are read. */
  dueType?: DueType | undefined;
  /** The field that takes the focus from "try again". */
  nextField: string;
  /** What is said of an entry that has been used up, where something about it can still be changed. */
  closedText?: string | undefined;
  /**
   * A booking about it has no answer and can still be repeated (`booking.hasUnanswered`): that it is used up may be the work of that booking,
   * and `<BookingFields>` says what is going on.
   */
  unanswered?: boolean;
}>();
const { t } = useText();
const texts = useStockTexts();
const now = computed(() => props.entry.current.value);
const further = computed(() => [texts.chillFrom(now.value), now.value.containerType?.name, now.value.note]
  .filter((part) => part !== undefined).join(' · '));
</script>

<template>
  <div class="entry-summary" role="group" :aria-label="t('web.booking.entry.label')">
    <strong class="entry-summary__name">{{ now.product.name }}</strong>
    <span>{{ texts.place(now) }}</span>
    <span>
      <span class="entry-summary__amount">{{ texts.amount(now.stockAmount) }}</span>{{ ' · ' }}{{ texts.due(now) }}<strong
        v-if="texts.isExpired(now)" class="entry-summary__expired">{{ ' ' }}{{
          dueType === 'USE_BY' ? t('web.booking.stock.pastUseBy') : t('web.booking.stock.pastDate') }}</strong>
    </span>
    <span v-if="further !== ''">{{ further }}</span>
  </div>
  <ReferenceFailure :list="entry.reading" :text="t('web.booking.entry.readFailed')" :next-field="nextField" />
  <UiMessage v-if="entry.state.value === 'closed' && !unanswered" politeness="polite">{{ closedText ?? t('web.booking.entry.closed') }}</UiMessage>
  <UiMessage v-else-if="entry.state.value === 'gone'" politeness="polite">{{ t('web.booking.entry.missing') }}</UiMessage>
</template>

<style scoped>
.entry-summary {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-1);
  overflow-wrap: anywhere;
}

.entry-summary__amount {
  font-weight: 600;
}

.entry-summary__expired {
  color: var(--app-danger);
}
</style>
