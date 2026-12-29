<script setup lang="ts">
import { computed, onScopeDispose, useTemplateRef, watch } from 'vue';
import { keepInView } from '@/shared/booking/form';
import { useStoredMessages } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { UiMessage } from '@/shared/ui';
import type { StockNotice } from './stockPreview';

/** W05.4, D66: why a press saved nothing although nothing is wrong: the page did not show yet what would be booked. */
const props = defineProps<{ notice: StockNotice | undefined }>();
const { t } = useText();
const messages = useStoredMessages();
const text = computed(() => {
  switch (props.notice?.reason) {
    case undefined: return undefined;
    case 'changed': return t('web.lookup.stock.changed', [props.notice.fields.map((name) => messages.text(name)).join(', ')]);
    case 'effect': return t('web.lookup.stock.effect');
    default: return t('web.lookup.stock.unchecked');
  }
});

/** What it is about can have grown above it, and pushed it off the screen. */
const said = useTemplateRef<HTMLElement>('said');
let stopShowing: (() => void) | undefined;
watch(() => props.notice, () => {
  stopShowing?.();
  stopShowing = said.value === null ? undefined : keepInView(said.value, document.body);
}, { flush: 'post' });
onScopeDispose(() => stopShowing?.());
</script>

<template>
  <div v-if="text !== undefined" ref="said">
    <UiMessage tone="info" politeness="polite">{{ text }}</UiMessage>
  </div>
</template>
