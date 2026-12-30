<script setup lang="ts">
import { bookedNotices, dismissBookedNotice } from '@/shared/booking/confirmation';
import BookedNoticeItem from './BookedNoticeItem.vue';

/** W00.8: the confirmations of bookings in the notice area, which loads this with the first of them. */
defineProps<{ dismiss: (remove: () => void) => unknown }>();
const notices = bookedNotices();
</script>

<template>
  <div v-for="(notice, index) in notices" :key="notice.id" class="booked-notices__item">
    <BookedNoticeItem :notice="notice" :newest="index === notices.length - 1" @expired="dismissBookedNotice(notice.id)"
      @dismiss="dismiss(() => dismissBookedNotice(notice.id))" />
  </div>
</template>

<style scoped>
/* as every notice: an opaque ground below the translucent tint */
.booked-notices__item {
  background: var(--app-surface);
  border-radius: var(--app-radius);
}
</style>
