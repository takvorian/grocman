<script setup lang="ts">
import { computed, onScopeDispose, ref } from 'vue';
import NotificationList from '@/app/notifications/NotificationList.vue';
import { useQuickActions } from '@/app/notifications/quickActions';
import { useNotifications, type Notification } from '@/app/notifications/source';
import { useStockBooking } from '@/shared/booking';
import { keepingFocus } from '@/shared/composables/focusReturn';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { ReferenceFailure } from '@/shared/record';
import { UiButton } from '@/shared/ui';
import HomePanel from './HomePanel.vue';

/**
 * W02.3, FM-N-2: the open notifications, newest first; the first ones, and all with "show all". Nothing is read by itself
 * here, because this page is where every visit begins: the number at the bell goes when the bell is opened, or with "mark all
 * as read".
 */
const PLACE = 'page';
const FIRST = 6;
const HOME_ID = 'home-notifications';
const { t } = useText();
const format = useFormat();
const source = useNotifications();
const actions = useQuickActions();
const booking = useStockBooking(() => source.settled());
onScopeDispose(actions.attach(PLACE, (request) => booking.book(request)));

const all = computed(() => source.list ?? []);
const showsAll = ref(false);
const shown = computed(() => all.value.filter(({ id }, index) => showsAll.value || index < FIRST || source.isKept(id)));
const hasUnread = computed(() => (source.unread ?? 0) > 0);
const marking = ref(false);
const failure = { failed: computed(() => source.failed), loading: computed(() => source.loading), load: () => source.refresh() };

/** The button leaves with the last unread one, before the focus is looked after. */
async function markAllRead(): Promise<void> {
  if (marking.value) {
    return;
  }
  marking.value = true;
  await keepingFocus(async () => {
    try {
      await source.markAllRead();
    } finally {
      marking.value = false;
    }
  });
}

const isNew = ({ read }: Notification): boolean => !read;
</script>

<template>
  <HomePanel :id="HOME_ID" :title="t('web.notifications.title')">
    <template #actions>
      <UiButton v-if="hasUnread || marking" variant="quiet" icon="check" :label="t('web.notifications.markRead')"
        :busy="marking" @click="markAllRead" />
    </template>
    <ReferenceFailure :list="failure" :text="t('web.notifications.failed')" :next-field="HOME_ID" />
    <p v-if="source.list === undefined && !source.failed">{{ t('web.notifications.loading') }}</p>
    <p v-else-if="source.list?.length === 0">{{ t('web.notifications.none') }}</p>
    <NotificationList class="home-wide" :place="PLACE" :notifications="shown" :is-new="isNew" />
    <UiButton v-if="all.length > FIRST" variant="secondary" :aria-expanded="showsAll ? 'true' : 'false'"
      :label="showsAll ? t('web.notifications.showFewer') : t('web.notifications.showAll', [format.number(all.length)])"
      @click="showsAll = !showsAll" />
    <p v-if="showsAll && source.beyond > 0">{{ t('web.notifications.beyond', [format.number(source.beyond)]) }}</p>
  </HomePanel>
</template>
