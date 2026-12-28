<script setup lang="ts">
import { computed, nextTick, shallowRef, watch } from 'vue';
import { useRoute } from 'vue-router';
import { ErrorCode, isApiError } from '@/api';
import { rememberFocus } from '@/shared/composables/focusReturn';
import { useReading } from '@/shared/composables/useReading';
import { useText } from '@/shared/i18n';
import { ReferenceFailure } from '@/shared/record';
import { UiMessage, UiPageHeader } from '@/shared/ui';
import { loadTransaction } from './journalApi';
import { LIST_ID } from './journalLines';
import JournalList from './JournalList.vue';
import { journalPreset, momentOf, type BookingMoment } from './journalPreset';

/**
 * W21: the page of the journal for its address: with presets, or with one booking (`?transactionId=`), to which a reversal
 * that could not be made elsewhere and the bookings that block one lead. The list is made anew for each address.
 */
const { t } = useText();
const route = useRoute();
/** The address of this page; on the way to another one the list stays as it is. */
const query = shallowRef(route.query);
watch(() => route.query, (next) => {
  if (route.name === 'journal') {
    query.value = next;
  }
});
const preset = computed(() => journalPreset(query.value));
const address = computed(() => JSON.stringify(preset.value));

/** The booking the address names: its moment, or `undefined` inside when there is no such booking. */
const booking = useReading(async (signal): Promise<{ moment: BookingMoment | undefined }> => {
  const { transactionId } = preset.value;
  if (transactionId === undefined) {
    return { moment: undefined };
  }
  try {
    return { moment: momentOf(await loadTransaction(transactionId, signal)) };
  } catch (error) {
    if (isApiError(error) && error.code === ErrorCode.NOT_FOUND) {
      return { moment: undefined };
    }
    throw error;
  }
});
const wanted = computed(() => preset.value.transactionId);
const moment = computed(() => {
  const read = booking.value.value?.moment;
  return read?.transactionId === wanted.value ? read : undefined;
});
const isMissing = computed(() => wanted.value !== undefined && !booking.loading.value && booking.value.value !== undefined
  && moment.value === undefined);
const isReady = computed(() => wanted.value === undefined || moment.value !== undefined || isMissing.value);

watch(address, async () => {
  const restore = rememberFocus();
  if (wanted.value !== undefined) {
    void booking.load();
  }
  await nextTick();
  await restore(); // the link that led here has gone with its list
}, { immediate: true });
</script>

<template>
  <UiPageHeader :title="t('web.journal.title')" />
  <ReferenceFailure v-if="wanted !== undefined" :list="booking" :text="t('web.journal.one.failed')" :next-field="LIST_ID" />
  <p v-if="!isReady && booking.loading.value">{{ t('web.journal.one.loading') }}</p>
  <template v-if="isReady">
    <UiMessage v-if="wanted !== undefined" class="journal-one" tone="info" politeness="polite">
      {{ isMissing ? t('web.journal.one.missing') : t('web.journal.one.shown') }}
      <RouterLink :to="{ name: 'journal' }">{{ t('web.journal.one.showAll') }}</RouterLink>
    </UiMessage>
    <JournalList :key="address" :preset="preset.filters" :moment="moment" />
  </template>
</template>

<style scoped>
.journal-one {
  margin-bottom: var(--app-space-4);
}
</style>
