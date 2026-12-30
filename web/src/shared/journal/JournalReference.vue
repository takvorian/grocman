<script setup lang="ts">
import { computed } from 'vue';
import { journalOf } from '@/shared/booking/reversal';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import type { JournalLine } from './journalLines';
import { useJournalTexts } from './journalTexts';

/** W21.2: what a line refers to, one thing below the other; a booking and its reversal lead to each other (`leads`). */
const props = defineProps<{ line: JournalLine; leads: boolean }>();
const { t } = useText();
const format = useFormat();
const texts = useJournalTexts();

const linked = computed(() => {
  const { reversesTransactionId, reversedByTransactionId, reversedAt } = props.line;
  if (reversesTransactionId !== undefined) {
    return { id: reversesTransactionId, text: t('web.journal.reverses') };
  }
  return reversedByTransactionId === undefined ? undefined : { id: reversedByTransactionId,
    text: reversedAt === undefined ? t('web.journal.reversed') : t('web.journal.reversedAt', [format.dateTime(reversedAt)]) };
});
const parts = computed(() => texts.reference(props.line));
</script>

<template>
  <ul v-if="linked !== undefined || parts.length > 0" class="journal-reference">
    <li v-if="linked !== undefined">
      <RouterLink v-if="leads" :to="journalOf(linked.id)">{{ linked.text }}</RouterLink>
      <template v-else>{{ linked.text }}</template>
    </li>
    <li v-for="part in parts" :key="part">{{ part }}</li>
  </ul>
  <template v-else>–</template>
</template>

<style scoped>
.journal-reference {
  padding: 0;
  margin: 0;
  list-style: none;
  overflow-wrap: anywhere;
}
</style>
