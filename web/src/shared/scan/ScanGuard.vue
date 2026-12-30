<script setup lang="ts">
import { shallowRef, useTemplateRef } from 'vue';
import { contentOf, putBack, type InputContent } from '@/shared/composables/scannerInput';
import { useText, type TextKey } from '@/shared/i18n';
import { UiMessage } from '@/shared/ui';
import { useSaidAboveDrawer } from './scanNotice';
import { placeAround, usePlaceScanner } from './scanPlace';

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

/** The last scan; `count` tells it from the one before, which may have had the same code: every scan is said. */
const ignored = shallowRef<{ code: string; count: number }>();
let count = 0;
useSaidAboveDrawer(() => root.value, () => (ignored.value === undefined ? undefined : { key: props.text, args: [ignored.value.code] }));
usePlaceScanner<InputContent | undefined>({
  place: () => placeAround(root.value),
  isBlocked: () => false,
  before: contentOf,
  scanned(code, before) {
    if (before !== undefined) {
      putBack(before);
    }
    count += 1;
    ignored.value = { code, count };
  },
  keyInPlace(event) {
    if (event.key === 'Enter' && event.target instanceof HTMLInputElement && event.target.form !== null) {
      event.preventDefault(); // or the browser would send the form
    }
  },
});
</script>

<template>
  <div ref="root" class="scan-guard">
    <UiMessage v-if="ignored !== undefined" tone="info" politeness="polite" :dismiss-label="t('web.list.dismiss')"
      @dismiss="ignored = undefined">
      <span :key="ignored.count">{{ t(props.text, [ignored.code]) }}</span>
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
