<script setup lang="ts">
import { computed } from 'vue';
import { isHexColor, readableTextColor } from './color';
import { usePassedAttributes } from './passedAttributes';

/**
 * FM-K-1: a coloured marker with its label (a key, a tag). The label is always written, so the colour never carries
 * the information alone; the text colour is the darker or the lighter one, whichever contrasts more with the colour,
 * and a thin frame keeps a colour close to the page's background visible in the light and the dark scheme. A colour
 * that is not `#RRGGBB` shows the neutral marker.
 */
const props = defineProps<{
  color: string;
  label: string;
  /** A long label goes on below instead of being cut off, so it widens no column of a table. */
  wraps?: boolean;
}>();
defineOptions({ inheritAttrs: false });
const passed = usePassedAttributes();
const style = computed(() => (isHexColor(props.color)
  ? { backgroundColor: props.color, color: readableTextColor(props.color) } : {}));
</script>

<template>
  <span v-bind="passed" class="ui-color-marker" :class="{ 'ui-color-marker--wrapping': wraps }" :style="style">{{ label }}</span>
</template>

<style>
.ui-color-marker {
  display: inline-block;
  max-width: 100%;
  padding: 0.0625rem var(--app-space-2);
  overflow: hidden;
  font-size: 0.8125rem;
  line-height: 1.4;
  text-overflow: ellipsis;
  white-space: nowrap;
  vertical-align: middle;
  color: var(--app-text);
  background: var(--app-background);
  border: 1px solid var(--app-border-strong);
  border-radius: 999px;
}

.ui-color-marker--wrapping {
  white-space: normal;
  border-radius: var(--app-radius);
}
</style>
