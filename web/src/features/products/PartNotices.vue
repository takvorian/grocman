<script setup lang="ts">
import { keepingFocus } from '@/shared/composables/focusReturn';
import { TRY_AGAIN, useStoredMessages } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { UiButton, UiMessage } from '@/shared/ui';
import { COMPLETED_TEXTS, MISSING_TEXTS, noticeIdOf, type FollowUps, type MissingPart } from './followUps';
import { ProductsRoute } from './routeNames';

/** W05.5: what products created before still lack, with a new attempt, and what such an attempt has brought. */
const props = defineProps<{ followUps: FollowUps }>();
const { t } = useText();
const messages = useStoredMessages();

function missingText({ product, part, reason }: MissingPart): string {
  return t(MISSING_TEXTS[part].text, [product.name, messages.text(reason, TRY_AGAIN)]);
}
const repeat = (part: MissingPart): Promise<void> => keepingFocus(() => props.followUps.repeat(part), () => noticeIdOf(part));
</script>

<template>
  <UiMessage v-for="part in followUps.missing.value" :key="`${part.product.id}-${part.part}`"
    :dismiss-label="t('web.list.dismiss')" @dismiss="followUps.dismiss(part)">
    <span :id="noticeIdOf(part)" class="part-notices__row" tabindex="-1">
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
</template>

<style scoped>
.part-notices__row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--app-space-2) var(--app-space-3);
  overflow-wrap: anywhere;
}
</style>
