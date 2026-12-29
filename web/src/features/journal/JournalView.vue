<script setup lang="ts">
import { computed, nextTick, shallowRef, useTemplateRef, watch } from 'vue';
import { onBeforeRouteUpdate, useRoute } from 'vue-router';
import { usePageAccess } from '@/app/navigation/pageAccess';
import { rememberFocus } from '@/shared/composables/focusReturn';
import { useText } from '@/shared/i18n';
import JournalList from '@/shared/journal/JournalList.vue';
import { UiMessage, UiPageHeader } from '@/shared/ui';
import { bookingIn } from './wantedBooking';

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
/** The booking the server does not know. */
const unknown = shallowRef<number>();
const isMissing = computed(() => wanted.value !== undefined && unknown.value === wanted.value);
/** The booking shown alone. */
const shown = computed(() => (isMissing.value ? undefined : wanted.value));
/** The booking stands alone; the filters beside one that does not exist say nothing. */
const preset = computed(() => {
  if (wanted.value === undefined) {
    return query.value;
  }
  return isMissing.value ? {} : 'unfiltered';
});

const list = useTemplateRef<{ confirmDiscard(): Promise<boolean> }>('list');
onBeforeRouteUpdate(() => list.value?.confirmDiscard() ?? true);

watch([wanted, shown], async () => {
  const restore = rememberFocus();
  await nextTick();
  await restore(); // the link that led here has gone with its list
});
</script>

<template>
  <UiPageHeader :title="t('web.journal.title')" />
  <UiMessage v-if="wanted !== undefined" class="journal-one" tone="info" politeness="polite">
    {{ isMissing ? t('web.journal.one.missing') : t('web.journal.one.shown') }}
    <RouterLink :to="{ name: 'journal' }">{{ t('web.journal.one.showAll') }}</RouterLink>
  </UiMessage>
  <JournalList :key="shown" ref="list" :access="access" :preset="preset" :transaction-id="shown"
    @missing="unknown = wanted" />
</template>

<style scoped>
.journal-one {
  margin-bottom: var(--app-space-4);
}
</style>
