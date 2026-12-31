<script setup lang="ts">
import { computed } from 'vue';
import type { Ref as RecordRef } from '@/api';
import { keepingFocus } from '@/shared/composables/focusReturn';
import { useStoredMessages } from '@/shared/form';
import { useText, type TextKey } from '@/shared/i18n';
import { UiButton, UiMessage } from '@/shared/ui';
import type { CreationScans } from './creationScans';
import { EARLIER_NOTICE_ID, type FollowUps } from './followUps';
import PartNotices from './PartNotices.vue';
import { ProductsRoute } from './routeNames';

/**
 * W05.5: what happened beside the product being entered: the one saved before it, what that one still lacks, one that an
 * attempt before created after all, and scans. These stay in view, for a scan can be made anywhere on the page.
 */
const props = defineProps<{
  /** The product saved last, or the one the last barcode was added to. */
  done: { product: RecordRef; attached: string | undefined } | undefined;
  /** Created by an attempt whose answer was lost, without what was entered since. */
  earlier: RecordRef | undefined;
  /** Nobody knows whether that attempt created it; it holds what is entered now, or only what was entered then. */
  uncertain?: 'asEntered' | 'changedSince' | undefined;
  /** What became of the stock sent with it. */
  earlierStock?: TextKey | undefined;
  followUps: FollowUps;
  scans: CreationScans;
  /** Opened by another page: there is no "save & next". */
  called: boolean;
  /** Something is being saved: the buttons take no press, but one that has the focus keeps it (Q-UX-1). */
  busy: boolean;
}>();
const emit = defineEmits<{ dismiss: []; discard: []; use: [product: RecordRef] }>();
const { t } = useText();
const messages = useStoredMessages();

function earlierText(name: string): string {
  switch (props.uncertain) {
    case 'asEntered': return t('web.lookup.earlier.uncertain', [name]);
    case 'changedSince': return t('web.lookup.earlier.uncertainChanged', [name]);
    default: return t('web.lookup.earlier.text', [name]);
  }
}

const hasNotices = computed(() => props.done !== undefined || props.earlier !== undefined
  || props.followUps.missing.value.length > 0 || props.followUps.completed.value.length > 0);
</script>

<template>
  <div v-if="scans.waiting.value.length > 0 || scans.refused.value !== undefined || scans.repeated.value !== undefined"
    class="creation-notices creation-notices--waiting">
    <UiMessage v-if="scans.refused.value !== undefined" :dismiss-label="t('web.list.dismiss')"
      @dismiss="scans.dismissRefused()">
      <span :key="scans.refused.value.count">{{ t('web.lookup.refused', [scans.refused.value.code, messages.text(scans.refused.value.reason)]) }}</span>
    </UiMessage>
    <UiMessage v-if="scans.repeated.value !== undefined" tone="info" politeness="polite" :dismiss-label="t('web.list.dismiss')"
      @dismiss="scans.dismissRepeated()">
      <span :key="scans.repeated.value.count">{{ t('web.lookup.repeated', [scans.repeated.value.code]) }}</span>
    </UiMessage>
    <UiMessage v-if="scans.waiting.value.length > 0" tone="info">
      <span class="creation-notices__row">
        <span :key="scans.waitingCount.value">{{ scans.isReplaceable.value || called ? t('web.lookup.waiting.ready', [scans.waiting.value.join(', ')])
          : t('web.lookup.waiting.entering', [scans.waiting.value.join(', ')]) }}</span>
        <UiButton v-if="scans.isReplaceable.value" variant="secondary" :label="t('web.lookup.waiting.search')"
          :blocked="busy" @click="scans.next()" />
        <UiButton v-else variant="secondary" :label="t('web.lookup.waiting.discard')" :blocked="busy"
          @click="emit('discard')" />
        <UiButton variant="secondary" :label="t('web.lookup.waiting.forget', [scans.waiting.value[0] ?? ''])"
          @click="keepingFocus(() => scans.forget())" />
      </span>
    </UiMessage>
  </div>
  <div v-if="hasNotices" class="creation-notices">
    <UiMessage v-if="earlier !== undefined">
      <span :id="EARLIER_NOTICE_ID" class="creation-notices__row" tabindex="-1">
        <span>{{ earlierText(earlier.name) }} <template v-if="earlierStock !== undefined">{{ t(earlierStock) }}</template></span>
        <UiButton v-if="called" :label="t('web.lookup.use', [earlier.name])" :blocked="busy"
          @click="emit('use', earlier)" />
        <template v-else>
          <RouterLink :to="{ name: ProductsRoute.DETAIL, params: { id: earlier.id } }">
            {{ t('web.products.barcodes.toOwner', [earlier.name]) }}
          </RouterLink>
          <UiButton variant="secondary" :label="t('web.lookup.earlier.discard')" :blocked="busy"
            @click="emit('discard')" />
        </template>
      </span>
    </UiMessage>
    <PartNotices :follow-ups="followUps" />
    <UiMessage v-if="done !== undefined" tone="info" politeness="polite" :dismiss-label="t('web.list.dismiss')"
      @dismiss="emit('dismiss')">
      <span class="creation-notices__row">
        <span>{{ done.attached === undefined ? t('web.lookup.created', [done.product.name])
          : t('web.lookup.attached', [done.attached, done.product.name]) }}</span>
        <RouterLink :to="{ name: ProductsRoute.DETAIL, params: { id: done.product.id } }">
          {{ t('web.products.barcodes.toOwner', [done.product.name]) }}
        </RouterLink>
      </span>
    </UiMessage>
  </div>
</template>

<style scoped>
.creation-notices {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-2);
}

.creation-notices--waiting {
  position: sticky;
  top: 0;
  z-index: 1;
  background: var(--app-background); /* the tint of a message is translucent */
}

.creation-notices__row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--app-space-2) var(--app-space-3);
  overflow-wrap: anywhere;
}
</style>
