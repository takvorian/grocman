<script setup lang="ts">
import { computed, nextTick, shallowRef, watch } from 'vue';
import { useRoute } from 'vue-router';
import { ErrorCode, isApiError } from '@/api';
import { usePageAccess } from '@/app/navigation/pageAccess';
import { rememberFocus } from '@/shared/composables/focusReturn';
import { useReading } from '@/shared/composables/useReading';
import { useText } from '@/shared/i18n';
import { bookingIn, momentOf, type BookingMoment } from '@/shared/journal/bookingMoment';
import { loadTransaction } from '@/shared/journal/journalApi';
import { LIST_ID } from '@/shared/journal/journalLines';
import JournalList from '@/shared/journal/JournalList.vue';
import { ReferenceFailure } from '@/shared/record';
import { UiMessage, UiPageHeader } from '@/shared/ui';

/**
 * W21, W04.6: the page of the journal for its address: with filters from links of other pages (`productId`, `locationId`,
 * `type` and the keys of the others), or with one booking (`?transactionId=`), to which a reversal that could not be made
 * elsewhere and the bookings that block one lead. The list is made anew for each booking.
 */
const { t } = useText();
const access = usePageAccess();
const route = useRoute();
/** The address of this page; on the way to another one the list stays as it is. */
const query = shallowRef(route.query);
watch(() => route.query, (next) => {
  if (route.name === 'journal') {
    query.value = next;
  }
});
const wanted = computed(() => bookingIn(query.value));

/** The booking the address names: its moment, or `undefined` inside when there is no such booking. */
const booking = useReading(async (signal): Promise<{ moment: BookingMoment | undefined }> => {
  const transactionId = wanted.value;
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
const moment = computed(() => {
  const read = booking.value.value?.moment;
  return read?.transactionId === wanted.value ? read : undefined;
});
const isMissing = computed(() => wanted.value !== undefined && !booking.loading.value && booking.value.value !== undefined
  && moment.value === undefined);
const isReady = computed(() => wanted.value === undefined || moment.value !== undefined || isMissing.value);
/** The booking stands alone; the filters beside one that does not exist say nothing. */
const preset = computed(() => {
  if (wanted.value === undefined) {
    return query.value;
  }
  return isMissing.value ? {} : 'unfiltered';
});

watch(wanted, async () => {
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
    <JournalList :key="wanted" :access="access" :preset="preset" :moment="moment" />
  </template>
</template>

<style scoped>
.journal-one {
  margin-bottom: var(--app-space-4);
}
</style>
