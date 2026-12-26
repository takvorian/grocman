<script setup lang="ts">
import { computed } from 'vue';
import { isHexColor } from './color';
import { usePassedAttributes } from './passedAttributes';
import { APART_SHAPE, MARK_RADIUS, seriesStyle, type ChartPointKind } from './timeChart';

/**
 * W04.9: how a series, or a kind of its points, looks in `UiTimeChart`, for a legend or a table: decoration beside a
 * text that says what it stands for.
 */
defineOptions({ inheritAttrs: false });
const props = withDefaults(defineProps<{ styleIndex?: number; color?: string; kind?: ChartPointKind; line?: boolean }>(),
  { styleIndex: 0, color: undefined, kind: 'regular', line: false });
const passed = usePassedAttributes();
const style = computed(() => seriesStyle(props.styleIndex));
const colors = computed(() => (props.color !== undefined && isHexColor(props.color)
  ? { '--ui-chart-color': props.color } : {}));
const CROSS = APART_SHAPE;
</script>

<template>
  <svg v-bind="passed" class="ui-chart-marker" :class="{ 'ui-chart-marker--line': line }" :style="colors"
    :viewBox="line ? '-14 -10 28 20' : '-10 -10 20 20'" aria-hidden="true" focusable="false">
    <template v-if="line">
      <line class="ui-chart-marker__casing" x1="-14" x2="14" y1="0" y2="0" :stroke-dasharray="style.dash" />
      <line class="ui-chart-marker__stroke" x1="-14" x2="14" y1="0" y2="0" :stroke-dasharray="style.dash" />
    </template>
    <path v-if="kind === 'apart'" class="ui-chart-marker__cross" :d="CROSS" />
    <template v-else>
      <path class="ui-chart-marker__casing" :d="style.shape" />
      <circle v-if="kind === 'marked'" class="ui-chart-marker__mark" :r="MARK_RADIUS" />
      <path class="ui-chart-marker__shape" :d="style.shape" />
    </template>
  </svg>
</template>

<style>
.ui-chart-marker {
  flex: none;
  width: 1.25rem;
  height: 1.25rem;
  vertical-align: middle;
}

.ui-chart-marker--line {
  width: 1.75rem;
}

/* The colour of a store is free: a thin edge keeps a pale one visible on a light page and a dark one on a dark page. */
.ui-chart-marker__casing {
  fill: none;
  stroke: var(--app-text-muted);
  stroke-width: 3.5;
}

.ui-chart-marker__stroke {
  stroke: var(--ui-chart-color, var(--app-text));
  stroke-width: 2;
}

.ui-chart-marker__shape {
  fill: var(--ui-chart-color, var(--app-text));
  stroke: var(--ui-chart-color, var(--app-text));
  stroke-width: 2;
}

/* In the colour of the text, for the colour of a store can be that of the page. */
.ui-chart-marker__mark {
  fill: none;
  stroke: var(--app-text);
  stroke-width: 1.5;
}

.ui-chart-marker__cross {
  fill: none;
  stroke: var(--app-text-muted);
  stroke-width: 2;
}

/* SVG keeps its colours in forced colours, the page behind it does not. */
@media (forced-colors: active) {
  .ui-chart-marker__casing,
  .ui-chart-marker__mark,
  .ui-chart-marker__cross {
    stroke: CanvasText;
  }
}
</style>
