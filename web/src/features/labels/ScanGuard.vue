<script setup lang="ts">
import { onBeforeUnmount, onMounted, shallowRef, useTemplateRef } from 'vue';
import { contentOf, putBack, scannerInput, type InputContent } from '@/shared/composables/scannerInput';
import { useText, type TextKey } from '@/shared/i18n';
import { UiMessage } from '@/shared/ui';
import { takesKeys } from './scanPlace';

/**
 * W04.4, W27.1, W27.5: for a dialog or a page that takes no scan, while a hand scanner may be used on the page beside it.
 * It types the code and sends Enter, wherever the focus is: a scan is taken whole, the field it was typed into gets back
 * what it had, nothing is pressed or sent, and this says so. A scan that stalled is not recognised, so Enter in a field
 * never saves; only the button does. Covers the dialog it stands in, else the page.
 */
const props = defineProps<{
  /** What is said of a scan; `{0}` is the code. */
  text: TextKey;
}>();
const { t } = useText();
const root = useTemplateRef<HTMLElement>('root');
/** Keys that press the button or link with the focus, or change a check box. */
const PRESSING_KEYS: readonly string[] = ['Enter', ' '];

const ignored = shallowRef<string>();
const noticeScan = scannerInput<InputContent | undefined>({
  isBlocked: () => false,
  before: contentOf,
  scanned(code, before) {
    if (before !== undefined) {
      putBack(before);
    }
    ignored.value = code;
  },
});

const isTypedInto = (target: EventTarget | null): boolean => target instanceof HTMLTextAreaElement
  || target instanceof HTMLSelectElement || (target instanceof HTMLInputElement && target.type !== 'checkbox');

function keyPressed(event: KeyboardEvent): void {
  const { key, target } = event;
  const place = root.value?.closest<HTMLElement>('[role="dialog"], main') ?? null;
  if (!takesKeys(place, target)) {
    return;
  }
  const kind = noticeScan(event);
  if (kind === 'scanned' || (kind === 'following' && PRESSING_KEYS.includes(key) && !isTypedInto(target))) {
    event.preventDefault();
    event.stopPropagation();
  } else if (key === 'Enter' && target instanceof HTMLInputElement && target.form !== null) {
    event.preventDefault(); // or the browser would send the form
  }
}
onMounted(() => document.addEventListener('keydown', keyPressed, true));
onBeforeUnmount(() => document.removeEventListener('keydown', keyPressed, true));
</script>

<template>
  <div ref="root" class="scan-guard">
    <UiMessage v-if="ignored !== undefined" tone="info" politeness="polite" :dismiss-label="t('web.list.dismiss')"
      @dismiss="ignored = undefined">
      {{ t(props.text, [ignored]) }}
    </UiMessage>
  </div>
</template>

<style scoped>
/* Where the scan was made can be far below: the message stays in view, above the sticky cells of a table. */
.scan-guard {
  position: sticky;
  top: 0;
  z-index: 5;
  background: var(--app-surface);
  border-radius: var(--app-radius);
}

.scan-guard:empty {
  display: none;
}
</style>
