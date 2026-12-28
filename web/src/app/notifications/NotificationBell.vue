<script setup lang="ts">
import { computed, nextTick, onScopeDispose, ref, shallowRef, useTemplateRef, watch } from 'vue';
import { useRoute, useRouter, type RouteLocationRaw } from 'vue-router';
import { useReachable } from '@/app/navigation/reachable';
import { isApiError } from '@/api';
import { useStockBooking } from '@/shared/booking';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { ReferenceFailure } from '@/shared/record';
import { LAYER, UiButton, UiLiveRegion, useAnnouncer, usePopupClosing } from '@/shared/ui';
import NotificationList from './NotificationList.vue';
import { useQuickActions } from './quickActions';
import { useNotifications, type Notification } from './source';
import { useNotificationWords } from './words';

/**
 * W00.5: the bell in the header with the number of unread notifications, on every page. The button opens a panel below it with
 * the newest ones; Escape, a press beside it or leaving it closes it (`usePopupClosing`). A notification counts as read once
 * the open panel has shown it (FM-N-2); it stays marked as new until the panel is closed.
 *
 * Loaded by the header on its own, so that the start of the application does not wait for it.
 */
const PLACE = 'bell';
const HOME = { name: 'home' } as const;
const SHOWN = 8;
const PANEL_ID = 'notifications-panel';
const { t } = useText();
const format = useFormat();
const words = useNotificationWords();
const source = useNotifications();
const actions = useQuickActions();
const leadsTo = useReachable();
const route = useRoute();
const router = useRouter();
const booking = useStockBooking(() => source.settled());
const announcer = useAnnouncer();
const root = useTemplateRef<HTMLElement>('root');
const panel = useTemplateRef<HTMLElement>('panel');
const open = ref(false);
/** Shown by the panel since it opened and not read before. */
const fresh = shallowRef<ReadonlySet<number>>(new Set());

const shown = computed(() => (source.list ?? []).filter(({ id }, index) => index < SHOWN || source.isKept(id)));
/** Open ones the panel does not show. */
const more = computed(() => source.total - shown.value.length);
const unread = computed(() => source.unread ?? 0);
/** Without a number until one is known. */
const label = computed(() => {
  if (source.unread === undefined) {
    return t('web.notifications.title');
  }
  return source.unread === 0 ? t('web.notifications.bell') : t('web.notifications.bellUnread', [format.number(source.unread)]);
});

const opener = (): HTMLElement | null | undefined => root.value?.querySelector<HTMLElement>('button');
let detach = (): void => undefined;

function close(): void {
  open.value = false;
  fresh.value = new Set();
  detach();
}

/** What the open panel shows is read, each once per opening: a mark that fails is made at the next one. */
async function readShown(): Promise<void> {
  const unread = shown.value.filter(({ id, read }) => !read && !fresh.value.has(id)).map(({ id }) => id);
  if (unread.length === 0) {
    return;
  }
  fresh.value = new Set([...fresh.value, ...unread]);
  try {
    await source.markRead(unread);
  } catch (error) {
    if (!isApiError(error)) { // else the number stays as it is, which says enough
      throw error;
    }
  }
}
watch(shown, () => (open.value ? readShown() : undefined));

async function toggle(): Promise<void> {
  if (open.value) {
    close();
    return;
  }
  open.value = true;
  detach = actions.attach(PLACE, (request) => {
    // the panel closes when the dialog takes the focus: afterwards it is back on the bell
    close();
    opener()?.focus();
    return booking.book(request);
  });
  void readShown();
  await nextTick();
  panel.value?.focus();
}

/** A link out of the panel: a new page takes the focus to its heading, the same page leaves it on the bell. */
function followed(to: RouteLocationRaw): void {
  if (router.resolve(to).path === route.path) {
    opener()?.focus();
  }
  close();
}

const closing = usePopupClosing({ root, isOpen: () => open.value, close, opener });
onScopeDispose(() => detach());

/** W00.5: only what is new, once; not what was there when the page was opened. */
watch(() => source.arrived, (arrived) => {
  const [first] = arrived;
  if (first !== undefined) {
    announcer.announce(arrived.length === 1 ? t('web.notifications.arrivedOne', [words.sentence(first)])
      : t('web.notifications.arrived', [format.number(arrived.length)]));
  }
});

const isNew = ({ id, read }: Notification): boolean => !read || fresh.value.has(id);
const failure = { failed: computed(() => source.failed), loading: computed(() => source.loading), load: () => source.refresh() };
</script>

<template>
  <div ref="root" class="notification-bell" @focusout="closing.onFocusout" @keydown="closing.onKeydown">
    <UiButton icon="notifications" variant="quiet" :aria-label="label" :tooltip="t('web.notifications.title')"
      :aria-expanded="open ? 'true' : 'false'" :aria-controls="open ? PANEL_ID : undefined" @click="toggle" />
    <span v-if="unread > 0" class="notification-bell__count" aria-hidden="true">{{ format.number(unread) }}</span>
    <UiLiveRegion :announcer="announcer" />
    <section v-if="open" :id="PANEL_ID" ref="panel" class="notification-bell__panel" :aria-label="t('web.notifications.title')"
      tabindex="-1" data-focus-home :style="{ zIndex: LAYER.popups }">
      <h2>{{ t('web.notifications.title') }}</h2>
      <ReferenceFailure :list="failure" :text="t('web.notifications.failed')" :next-field="PANEL_ID" />
      <p v-if="source.list === undefined && !source.failed">{{ t('web.notifications.loading') }}</p>
      <p v-else-if="source.list?.length === 0">{{ t('web.notifications.none') }}</p>
      <NotificationList :place="PLACE" :notifications="shown" :is-new="isNew" @follow="followed" />
      <RouterLink v-if="more > 0 && leadsTo(HOME.name)" :to="HOME" @click="followed(HOME)">
        {{ t('web.notifications.more', [format.number(more)]) }}
      </RouterLink>
    </section>
  </div>
</template>

<style scoped>
.notification-bell {
  position: relative;
}

.notification-bell__count {
  position: absolute;
  top: 0;
  right: 0;
  min-width: 1.125rem;
  padding: 0 0.25rem;
  font-size: 0.6875rem;
  font-weight: 700;
  line-height: 1.125rem;
  text-align: center;
  color: var(--app-selected-text);
  background: var(--app-selected);
  border-radius: 999px;
  pointer-events: none;
}

.notification-bell__panel {
  position: absolute;
  top: calc(100% + var(--app-space-2));
  right: 0;
  width: 26rem;
  max-height: calc(100vh - var(--app-header-height) - var(--app-space-5));
  padding: var(--app-space-4);
  overflow-y: auto;
  background: var(--app-surface);
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
  box-shadow: 0 8px 24px rgb(0 0 0 / 18%);
}

.notification-bell__panel h2 {
  margin: 0;
  font-size: 1rem;
}

/* W00.5 at 390 px: the panel takes the window, whatever stands beside the bell. */
@media (max-width: 640px) {
  .notification-bell__panel {
    position: fixed;
    top: calc(var(--app-header-height) + var(--app-space-1));
    right: var(--app-space-2);
    left: var(--app-space-2);
    width: auto;
  }
}
</style>
