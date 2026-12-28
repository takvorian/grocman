<script setup lang="ts">
import { computed } from 'vue';
import { useReachable } from '@/app/navigation/reachable';
import { useSessionStore } from '@/app/stores/session';
import { BOOKING_KINDS, isBookingAvailable, type BookingRequest, type BookingResult } from '@/shared/booking';
import { useText } from '@/shared/i18n';
import { UiButton } from '@/shared/ui';
import HomePanel from './HomePanel.vue';

/**
 * W02: in place of numbers that are all 0 when there is no stock at all (a new installation): what to do first, each step
 * only for who may do it.
 */
const props = defineProps<{ book: (request: BookingRequest) => Promise<BookingResult | undefined> }>();
const PANEL_ID = 'home-first-steps';
const LOCATIONS = { name: 'locations' } as const;
const PRODUCTS = { name: 'products' } as const;
const PURCHASE = BOOKING_KINDS.purchase;
const { t } = useText();
const session = useSessionStore();
const leadsTo = useReachable();
const purchase = (): Promise<BookingResult | undefined> => props.book({ kind: 'purchase' });
const mayCreate = computed(() => session.holdsAny(['MASTERDATA_WRITE']));
const mayPurchase = computed(() => isBookingAvailable('purchase') && session.holdsAny([PURCHASE.permission]));
</script>

<template>
  <HomePanel :id="PANEL_ID" :title="t('web.home.empty')">
    <p>{{ mayCreate || mayPurchase ? t('web.home.firstSteps') : t('web.home.emptyReader') }}</p>
    <ol v-if="mayCreate || mayPurchase" class="home-steps">
      <li v-if="mayCreate && leadsTo(LOCATIONS.name)"><RouterLink :to="LOCATIONS">{{ t('web.home.stepLocations') }}</RouterLink></li>
      <li v-if="mayCreate && leadsTo(PRODUCTS.name)"><RouterLink :to="PRODUCTS">{{ t('web.home.stepProducts') }}</RouterLink></li>
      <li v-if="mayPurchase">
        <UiButton variant="secondary" :icon="PURCHASE.icon" :label="t('web.home.stepPurchase')" @click="purchase" />
      </li>
    </ol>
  </HomePanel>
</template>

<style scoped>
.home-steps {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-2);
  margin: 0;
  padding-left: var(--app-space-5);
}
</style>
