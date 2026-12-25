<script setup lang="ts">
import type { Ref as RecordRef } from '@/api';
import { keepingFocus } from '@/shared/composables/focusReturn';
import { TRY_AGAIN, useStoredMessages } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { UiButton, UiMessage } from '@/shared/ui';
import type { CreationScans } from './creationScans';
import { MISSING_TEXTS, type FollowUps, type MissingPart } from './followUps';
import { ProductsRoute } from './routeNames';

/**
 * W05.5: what happened beside the product being entered: the one saved before it, what that one still lacks, and
 * barcodes scanned meanwhile. These stay in view, for a scan can be made anywhere on the page.
 */
const props = defineProps<{
  /** The product saved last, or the one the last barcode was added to. */
  done: { product: RecordRef; attached: string | undefined } | undefined;
  followUps: FollowUps;
  scans: CreationScans;
  /** Opened by another page: there is no "save & next". */
  called: boolean;
  busy: boolean;
}>();
const emit = defineEmits<{ dismiss: []; discard: [] }>();
const { t } = useText();
const messages = useStoredMessages();

function missingText({ product, part, reason }: MissingPart): string {
  return t(MISSING_TEXTS[part].text, [product.name, messages.text(reason, TRY_AGAIN)]);
}
const repeat = (part: MissingPart): Promise<void> => keepingFocus(() => props.followUps.repeat(part));
</script>

<template>
  <div v-if="scans.waiting.value.length > 0" class="creation-notices creation-notices--waiting">
    <UiMessage tone="info">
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
  <div v-if="done !== undefined || followUps.missing.value.length > 0" class="creation-notices">
    <UiMessage v-for="part in followUps.missing.value" :key="`${part.product.id}-${part.part}`"
      :dismiss-label="t('web.list.dismiss')" @dismiss="followUps.dismiss(part)">
      <span class="creation-notices__row">
        <span>{{ missingText(part) }}</span>
        <UiButton v-if="part.repeatable" variant="secondary" icon="reload" :label="t('web.record.failed.retry')"
          :busy="followUps.running.value" @click="repeat(part)" />
        <RouterLink :to="{ name: ProductsRoute.DETAIL, params: { id: part.product.id } }">
          {{ t('web.products.barcodes.toOwner', [part.product.name]) }}
        </RouterLink>
      </span>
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
