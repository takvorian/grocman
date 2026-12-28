<script setup lang="ts">
import { computed, onMounted, watch } from 'vue';
import { api, call } from '@/api';
import { useSessionStore } from '@/app/stores/session';
import { useStockBooking, type BookingRequest, type BookingResult } from '@/shared/booking';
import { useRegularRefresh } from '@/shared/composables/regularRefresh';
import { useReading, type ReadingOptions } from '@/shared/composables/useReading';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { PageNote } from '@/shared/record';
import { UiMessage, UiPageHeader } from '@/shared/ui';
import HomeBookings from './HomeBookings.vue';
import HomeFirstSteps from './HomeFirstSteps.vue';
import HomeLeftovers from './HomeLeftovers.vue';
import HomeNotifications from './HomeNotifications.vue';
import HomeQuickAccess from './HomeQuickAccess.vue';
import HomeTiles from './HomeTiles.vue';
import { HOME_TILES } from './homeTiles';

/**
 * W02: what is to be done today. Every number and list is the server's; each part is there for who may read it, and all follow
 * every change of the stock. Without any stock the first steps stand in place of the numbers.
 */
const LINES = 5;
const { t } = useText();
const format = useFormat();
const session = useSessionStore();
const displayName = computed(() => session.user?.displayName ?? '');
/** L4: today in the installation's time zone, not the browser's. */
const today = computed(() => format.date(format.today()));

const seesStock = computed(() => session.holdsAny(['STOCK_READ']));
/** As the server: who sees the stock sees its bookings. */
const seesBookings = computed(() => session.holdsAny(['STOCK_READ', 'JOURNAL_READ']));

const tiles = useReading(async (signal) => (await Promise.all(HOME_TILES
  .filter(({ permission }) => session.holdsAny([permission])).map((source) => source.read(signal)))).flat());
const leftovers = useReading((signal) => call(api.listLeftovers({ query: { size: LINES }, signal })));
const bookings = useReading((signal) => call(api.listStockJournal({ query: { size: LINES }, signal })));
/** Whether there is any stock; asked only when nothing else has shown some. */
const stocked = useReading(async (signal) => (await call(api.getStockOverview({ query: { size: 1 }, signal }))).totalElements > 0);

/** The counters are all 0 and nothing is left over: true of an empty stock, and of one in good order. */
const looksEmpty = computed(() => tiles.value.value?.every(({ count }) => count === 0) === true
  && leftovers.value.value?.totalElements === 0);
const isEmpty = computed(() => looksEmpty.value && stocked.value.value === false);

async function reload(how?: ReadingOptions): Promise<void> {
  await Promise.all([
    ...(seesStock.value ? [tiles.load(how), leftovers.load(how)] : []), ...(seesBookings.value ? [bookings.load(how)] : [])]);
  if (looksEmpty.value) {
    await stocked.load(how);
  }
}
const stockBooking = useStockBooking(() => reload());
const book = (request: BookingRequest): Promise<BookingResult | undefined> => stockBooking.book(request);
onMounted(() => reload());
watch([seesStock, seesBookings], () => reload());
useRegularRefresh(() => reload({ background: true })); // with the notifications, whatever they say
/** The page names no time of reading, so it says when what it shows is not of now. */
const isOutdated = computed(() => [tiles, leftovers, bookings].some(({ outdated }) => outdated.value));
</script>

<template>
  <UiPageHeader :title="t('web.home.title')">
    <template #actions><HomeQuickAccess :book="book" /></template>
  </UiPageHeader>
  <div class="home">
    <div>
      <p>{{ t('web.home.welcome', [displayName]) }}</p>
      <p class="home__today">{{ t('web.home.today', [today]) }}</p>
    </div>
    <PageNote v-if="!seesStock">{{ t('web.home.withoutStock') }}</PageNote>
    <UiMessage v-if="isOutdated" tone="info" politeness="polite">{{ t('web.home.outdated') }}</UiMessage>
    <HomeFirstSteps v-if="isEmpty" :book="book" />
    <HomeTiles v-else-if="seesStock" :reading="tiles" />
    <div class="home__columns">
      <HomeNotifications v-if="seesStock" />
      <div class="home__side">
        <HomeLeftovers v-if="seesStock && !isEmpty" :reading="leftovers" />
        <HomeBookings v-if="seesBookings" :reading="bookings" />
      </div>
    </div>
  </div>
</template>

<style scoped>
.home,
.home__side {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
  min-width: 0;
}

.home p {
  margin: 0;
}

.home__today {
  color: var(--app-text-muted);
}

.home__columns {
  display: grid;
  grid-template-columns: minmax(0, 3fr) minmax(0, 2fr);
  gap: var(--app-space-4);
  align-items: start;
}

/* the lines of the leftovers and the bookings */
.home :deep(.home-lines) {
  margin: 0;
  padding: 0;
  list-style: none;
}

.home :deep(.home-lines li) {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0 var(--app-space-3);
  padding: var(--app-space-2) 0;
  border-bottom: 1px solid var(--app-border);
  overflow-wrap: anywhere;
}

.home :deep(.home-lines li:last-child) {
  border-bottom: 0;
}

@media (max-width: 1023px) {
  .home__columns {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
