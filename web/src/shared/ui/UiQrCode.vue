<script setup lang="ts">
import { shallowRef, watchEffect } from 'vue';
import { usePassedAttributes } from './passedAttributes';

/**
 * A QR code drawn in the browser (D10, no remote service) as an SVG image with a text alternative (`label`). The
 * encoder (uqr, MIT) is loaded only when a code is shown, so it costs the start of the application nothing. Dark
 * modules on a white ground with a quiet zone, also in the dark colour scheme: scanners need the contrast.
 */
const props = withDefaults(defineProps<{ content: string; label: string; size?: number }>(), { size: 240 });
defineOptions({ inheritAttrs: false });
const passed = usePassedAttributes();
/** Modules around the code that stay white (the quiet zone of the standard). */
const QUIET_ZONE = 4;

const drawing = shallowRef<{ width: number; path: string }>();

async function draw(content: string): Promise<void> {
  const { encode } = await import('uqr');
  if (content !== props.content) {
    return; // a newer content is being drawn
  }
  const { data, size } = encode(content, { ecc: 'M', border: 0 });
  const path = data.flatMap((row, y) => row.map((dark, x) => (dark ? `M${x + QUIET_ZONE} ${y + QUIET_ZONE}h1v1h-1z` : '')))
    .join('');
  drawing.value = { width: size + 2 * QUIET_ZONE, path };
}

watchEffect(() => {
  void draw(props.content);
});
</script>

<template>
  <svg v-if="drawing !== undefined" v-bind="passed" class="ui-qr-code" role="img" :aria-label="label"
    :width="size" :height="size" :viewBox="`0 0 ${drawing.width} ${drawing.width}`" shape-rendering="crispEdges">
    <rect :width="drawing.width" :height="drawing.width" fill="#ffffff" />
    <path :d="drawing.path" fill="#000000" />
  </svg>
</template>

<style>
.ui-qr-code {
  display: block;
  max-width: 100%;
  height: auto;
}
</style>
