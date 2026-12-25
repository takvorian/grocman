<script setup lang="ts">
import { computed } from 'vue';
import type { Ref as RecordRef } from '@/api';
import { keepingFocus } from '@/shared/composables/focusReturn';
import { TRY_AGAIN, useStoredMessages } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { UiButton, UiMessage } from '@/shared/ui';
import type { CreationScans } from './creationScans';
import {
  COMPLETED_TEXTS, EARLIER_NOTICE_ID, MISSING_TEXTS, noticeIdOf, type FollowUps, type MissingPart,
} from './followUps';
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
  followUps: FollowUps;
  scans: CreationScans;
  /** Opened by another page: there is no "save & next". */
  called: boolean;
  busy: boolean;
}>();
const emit = defineEmits<{ dismiss: []; discard: []; use: [product: RecordRef] }>();
const { t } = useText();
const messages = useStoredMessages();

function missingText({ product, part, reason }: MissingPart): string {
  return t(MISSING_TEXTS[part].text, [product.name, messages.text(reason, TRY_AGAIN)]);
}
const hasNotices = computed(() => props.done !== undefined || props.earlier !== undefined
  || props.followUps.missing.value.length > 0 || props.followUps.completed.value.length > 0);
const repeat = (part: MissingPart): Promise<void> => keepingFocus(() => props.followUps.repeat(part), () => noticeIdOf(part));
</script>

<template>
  <div v-if="scans.waiting.value.length > 0 || scans.refused.value !== undefined"
    class="creation-notices creation-notices--waiting">
    <UiMessage v-if="scans.refused.value !== undefined" :dismiss-label="t('web.list.dismiss')"
      @dismiss="scans.dismissRefused()">
      {{ t('web.lookup.refused', [scans.refused.value.code, messages.text(scans.refused.value.reason)]) }}
    </UiMessage>
    <UiMessage v-if="scans.waiting.value.length > 0" tone="info">
      <span class="creation-notices__row">
        <span>{{ scans.isReplaceable.value || called ? t('web.lookup.waiting.ready', [scans.waiting.value.join(', ')])
          : t('web.lookup.waiting.entering', [scans.waiting.value.join(', ')]) }}</span>
        <UiButton v-if="scans.isReplaceable.value" variant="secondary" :label="t('web.lookup.waiting.search')"
          @click="scans.next()" />
        <UiButton v-else variant="secondary" :label="t('web.lookup.waiting.discard')" :disabled="busy"
          @click="emit('discard')" />
        <UiButton variant="secondary" :label="t('web.lookup.waiting.forget', [scans.waiting.value[0] ?? ''])"
          @click="keepingFocus(() => scans.forget())" />
      </span>
    </UiMessage>
  </div>
  <div v-if="hasNotices" class="creation-notices">
    <UiMessage v-if="earlier !== undefined">
      <span :id="EARLIER_NOTICE_ID" class="creation-notices__row" tabindex="-1">
        <span>{{ t('web.lookup.earlier.text', [earlier.name]) }}</span>
        <UiButton v-if="called" :label="t('web.lookup.use', [earlier.name])" @click="emit('use', earlier)" />
        <template v-else>
          <RouterLink :to="{ name: ProductsRoute.DETAIL, params: { id: earlier.id } }">
            {{ t('web.products.barcodes.toOwner', [earlier.name]) }}
          </RouterLink>
          <UiButton variant="secondary" :label="t('web.lookup.earlier.discard')" :disabled="busy" @click="emit('discard')" />
        </template>
      </span>
    </UiMessage>
    <UiMessage v-for="part in followUps.missing.value" :key="`${part.product.id}-${part.part}`"
      :dismiss-label="t('web.list.dismiss')" @dismiss="followUps.dismiss(part)">
      <span :id="noticeIdOf(part)" class="creation-notices__row" tabindex="-1">
        <span>{{ missingText(part) }}</span>
        <UiButton v-if="part.repeatable" variant="secondary" icon="reload" :label="t('web.record.failed.retry')"
          :busy="followUps.running.value" @click="repeat(part)" />
        <RouterLink :to="{ name: ProductsRoute.DETAIL, params: { id: part.product.id } }">
          {{ t('web.products.barcodes.toOwner', [part.product.name]) }}
        </RouterLink>
      </span>
    </UiMessage>
    <UiMessage v-for="part in followUps.completed.value" :key="`${part.product.id}-${part.part}`" tone="info"
      politeness="polite" :dismiss-label="t('web.list.dismiss')" @dismiss="followUps.dismiss(part)">
      <span :id="noticeIdOf(part)" tabindex="-1">{{ t(COMPLETED_TEXTS[part.part], [part.product.name]) }}</span>
    </UiMessage>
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
