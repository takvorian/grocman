<script setup lang="ts">
import { computed, useId } from 'vue';
import type { RouteLocationRaw } from 'vue-router';
import { useReachable } from '@/app/navigation/reachable';
import { BOOKING_KINDS } from '@/shared/booking';
import { TRY_AGAIN, useStoredMessages } from '@/shared/form/storedMessages';
import { useFormat } from '@/shared/format';
import { enumKey, textKey, useText } from '@/shared/i18n';
import { keepingFocus } from '@/shared/composables/focusReturn';
import { UiBadge, UiButton, UiMessage } from '@/shared/ui';
import { useQuickActions, type ActionState, type Place, type QuickAction } from './quickActions';
import { useNotificationSource, type Notification } from './source';
import { useNotificationWords } from './words';

/**
 * W02.3, W00.5: notifications in words, each with a link to its product and to its entry in the stock, and the quick action
 * that fits (`useQuickActions`). What became of an action is said at its notification, or above the list once that is gone.
 * `isNew`: it was not read before. The place around it shows what there is when the list is empty, and takes the focus
 * (`data-focus-home`) when a notification leaves with its button.
 */
const props = defineProps<{ place: Place; notifications: readonly Notification[]; isNew: (notification: Notification) => boolean }>();
/** The user goes to another page. */
const emit = defineEmits<{ follow: [to: RouteLocationRaw] }>();
const { t } = useText();
const format = useFormat();
const words = useNotificationWords();
const messages = useStoredMessages();
const actions = useQuickActions();
const source = useNotificationSource();
const leadsTo = useReachable();
const id = useId();
/** In place of the reason of the server in the language before. */
const REFUSED = textKey('web.notifications.refused');

const productRoute = ({ product }: Notification): RouteLocationRaw | undefined => (product !== undefined
  && leadsTo('product', { id: product.id }) ? { name: 'product', params: { id: product.id } } : undefined);

/** Its product in the stock list, with the status it is about. */
const stockRoute = ({ type, product }: Notification): RouteLocationRaw | undefined => (product !== undefined
  && type !== 'UNMAPPED_INGREDIENTS' && leadsTo('stock')
  ? { name: 'stock', query: { status: type, search: product.name } } : undefined);

function labelOf({ kind, target }: QuickAction): string {
  return target === undefined ? t(BOOKING_KINDS[kind].label) : t('web.notifications.moveTo', [target.name]);
}

const items = computed(() => props.notifications.map((notification) => {
  const state = actions.states.get(notification.id);
  return { notification, action: actions.actionOf(notification), toProduct: productRoute(notification), toStock: stockRoute(notification),
    isRunning: state?.is === 'running', lost: state?.is === 'lost' ? state : undefined,
    refused: state?.is === 'refused' && state.place === props.place ? state : undefined };
}));

/** Refusals of notifications that are not there any more. */
const orphans = computed(() => [...actions.states].flatMap(([of, state]) =>
  (state.is === 'refused' && state.place === props.place && !props.notifications.some((notification) => notification.id === of)
    ? [{ gone: of, state }] : [])));

const messageIdOf = (of: number): string => `${id}-message-${of}`;

function reasonOf({ reason }: Extract<ActionState, { is: 'refused' }>): string {
  return messages.text(reason, 'key' in reason ? TRY_AGAIN : REFUSED);
}

/** FM-BK-6: what is known of a move without an answer; in the other place it is there too, but not announced twice. */
function lostText({ id: of }: Notification, { reason }: Extract<ActionState, { is: 'lost' }>): string {
  const lost = source.isKnownSettled(of) ? t('web.notifications.lostSettled') : t('web.notifications.lost');
  return reason === undefined ? lost : t('web.notifications.lostAgain', [messages.text(reason, TRY_AGAIN), lost]);
}
const politenessOf = ({ place }: ActionState): 'polite' | 'assertive' => (place === props.place ? 'assertive' : 'polite');
const giveUp = (of: number): Promise<void> => keepingFocus(() => Promise.resolve(actions.giveUp(of)));

function run(notification: Notification, action: QuickAction): void {
  void actions.run(notification, action, props.place, () => (actions.states.has(notification.id)
    ? messageIdOf(notification.id) : undefined));
}
</script>

<template>
  <div class="notification-list">
    <div v-for="{ gone, state } in orphans" :id="messageIdOf(gone)" :key="gone" tabindex="-1">
      <UiMessage :dismiss-label="t('web.notifications.dismiss')" @dismiss="actions.dismiss(gone)">
        {{ t('web.notifications.ofProduct', [state.subject, reasonOf(state)]) }}
      </UiMessage>
    </div>
    <ul v-if="items.length > 0" class="notification-list__items">
      <li v-for="{ notification, action, toProduct, toStock, isRunning, lost, refused } in items" :key="notification.id"
        class="notification-list__item" :data-notification="notification.id">
        <div class="notification-list__text">
          <span class="notification-list__head">
            <RouterLink v-if="toProduct !== undefined" class="notification-list__name" :to="toProduct"
              @click="emit('follow', toProduct)">{{ words.name(notification) }}</RouterLink>
            <strong v-else class="notification-list__name">{{ words.name(notification) }}</strong>
            <UiBadge v-if="notification.product !== undefined" :tone="notification.type === 'EXPIRED' ? 'warning' : 'neutral'">
              {{ t(enumKey('NotificationType', notification.type)) }}
            </UiBadge>
            <UiBadge v-if="isNew(notification)" tone="accent">{{ t('web.notifications.new') }}</UiBadge>
          </span>
          <span v-if="words.entry(notification) !== undefined">{{ words.entry(notification) }}</span>
          <span v-if="words.matter(notification) !== undefined">{{ words.matter(notification) }}</span>
          <span class="notification-list__more">
            <span>{{ t('web.notifications.since', [format.dateTime(notification.createdAt)]) }}</span>
            <RouterLink v-if="toStock !== undefined" :to="toStock"
              :aria-label="t('web.notifications.inStockOf', [words.name(notification)])" @click="emit('follow', toStock)">
              {{ t('web.notifications.inStock') }}
            </RouterLink>
          </span>
        </div>
        <UiButton v-if="action !== undefined" class="notification-list__action" variant="secondary"
          :icon="BOOKING_KINDS[action.kind].icon" :label="labelOf(action)" :busy="isRunning"
          :aria-label="t('web.notifications.ofProduct', [labelOf(action), words.name(notification)])"
          @click="run(notification, action)" />
        <div v-if="refused !== undefined || lost !== undefined" :id="messageIdOf(notification.id)" tabindex="-1"
          class="notification-list__outcome">
          <UiMessage v-if="refused !== undefined" :dismiss-label="t('web.notifications.dismiss')"
            @dismiss="actions.dismiss(notification.id)">{{ reasonOf(refused) }}</UiMessage>
          <template v-else-if="lost !== undefined">
            <UiMessage :politeness="politenessOf(lost)">{{ lostText(notification, lost) }}</UiMessage>
            <UiButton variant="quiet" :label="t('web.notifications.giveUp')"
              :aria-label="t('web.notifications.ofProduct', [t('web.notifications.giveUp'), words.name(notification)])"
              @click="giveUp(notification.id)" />
          </template>
        </div>
      </li>
    </ul>
  </div>
</template>

<style scoped>
.notification-list,
.notification-list__items {
  display: flex;
  flex-direction: column;
  margin: 0;
  padding: 0;
  list-style: none;
}

.notification-list__item {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--app-space-2) var(--app-space-3);
  padding: var(--app-space-3) 0;
  border-bottom: 1px solid var(--app-border);
}

.notification-list__item:last-child {
  border-bottom: 0;
}

.notification-list__text {
  display: flex;
  flex: 1 1 14rem;
  flex-direction: column;
  min-width: 0;
  overflow-wrap: anywhere;
}

.notification-list__head,
.notification-list__more {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0 var(--app-space-2);
}

.notification-list__name {
  font-weight: 600;
}

.notification-list__more {
  font-size: 0.8125rem;
  color: var(--app-text-muted);
}

.notification-list__action {
  flex: none;
  max-width: 100%;
}

.notification-list__outcome {
  flex: 1 1 100%;
}
</style>
