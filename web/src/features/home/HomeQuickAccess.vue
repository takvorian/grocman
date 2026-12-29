<script setup lang="ts">
import { computed } from 'vue';
import { useSessionStore } from '@/app/stores/session';
import { BOOKING_KINDS, isBookingAvailable, type BookingRequest, type BookingResult } from '@/shared/booking';
import { keepingFocus } from '@/shared/composables/focusReturn';
import { createProductInDialog } from '@/shared/composables/productCreation';
import { showPageNotice } from '@/shared/composables/pageNotices';
import { textKey, useText } from '@/shared/i18n';
import { UiButton } from '@/shared/ui';

/** W02.5: the most frequent actions, each for who may do it and only when its dialog is there. */
const props = defineProps<{ book: (request: BookingRequest) => Promise<BookingResult | undefined> }>();
const KINDS = ['consumption', 'purchase'] as const;
const MASTER_DATA = ['MASTERDATA_WRITE'] as const;
const { t } = useText();
const session = useSessionStore();
const kinds = computed(() => KINDS.filter((kind) => isBookingAvailable(kind) && session.holdsAny([BOOKING_KINDS[kind].permission])));

const createProduct = (): Promise<void> => keepingFocus(async () => {
  const product = await createProductInDialog();
  if (product !== undefined) {
    showPageNotice({ key: textKey('web.home.productThere'), args: [product.name] }, 'information');
  }
});
</script>

<template>
  <UiButton v-for="kind in kinds" :key="kind" variant="secondary" :icon="BOOKING_KINDS[kind].icon" :label="t(BOOKING_KINDS[kind].label)"
    @click="props.book({ kind })" />
  <UiButton v-if="session.holdsAny(MASTER_DATA)" variant="secondary" icon="add" :label="t('web.home.createProduct')"
    @click="createProduct" />
</template>
