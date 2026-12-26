<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, shallowRef, useId, useTemplateRef } from 'vue';
import { isHexColor } from './color';
import { usePassedAttributes } from './passedAttributes';
import {
  APART_SHAPE, layOut, MARK_RADIUS, nearestPoint, seriesStyle, valueTicksOf, type ChartPeriod, type ChartSeries, type PlacedPoint,
} from './timeChart';
import UiChartMarker from './UiChartMarker.vue';

/**
 * W04.9: values over calendar dates as lines, one per series, each with its colour, its marker shape and its dashes and
 * named in the legend, so that no line needs its colour to be told apart. A `marked` point has a ring around its marker; a point
 * set `apart` is a cross beside the line and stands at the edge when it lies outside the range of the others. To
 * assistive technology the drawing is one picture (`label`, `description`): whoever uses the chart shows its values as
 * a table too and says so in the description. Pointing at a marker shows its `description`. Slot `legend`: further
 * entries (`<li>`), such as what a ring means.
 */
defineOptions({ inheritAttrs: false });
const props = defineProps<{
  label: string;
  description: string;
  legendLabel: string;
  series: readonly ChartSeries[];
  period: ChartPeriod;
  /** The most decimals `formatValue` shows. */
  valueDecimals: number;
  formatValue: (value: number) => string;
  formatDate: (date: string) => string;
}>();
defineSlots<{ legend?: () => unknown }>();
const passed = usePassedAttributes();
const descriptionId = useId();

/** Until the width is known; the drawing keeps its proportions to the text at every width. */
const DEFAULT_WIDTH = 640;
const HEIGHT = 300;
const MARGIN = { top: 12, right: 16, bottom: 32, beforeLabel: 8 };
const LABEL_CHARACTER_WIDTH = 7;
const DATE_LABEL_WIDTH = 110;
const REACH = 24;
const TOOLTIP_OFFSET = 12;

const frame = useTemplateRef<HTMLElement>('frame');
const width = ref(DEFAULT_WIDTH);
let observer: ResizeObserver | undefined;
function measure(): void {
  width.value = frame.value?.clientWidth || DEFAULT_WIDTH;
}
onMounted(() => {
  measure();
  observer = new ResizeObserver(measure);
  observer.observe(frame.value as HTMLElement);
});
onBeforeUnmount(() => observer?.disconnect());

const valueTicks = computed(() => ({ count: 5, decimals: props.valueDecimals }));
const isEmpty = computed(() => props.series.every(({ points }) => points.length === 0));
const labelWidth = computed(() => (isEmpty.value ? 0 : Math.max(...valueTicksOf(props.series, valueTicks.value)
  .map((value) => props.formatValue(value).length)) * LABEL_CHARACTER_WIDTH));
const area = computed(() => ({ left: labelWidth.value + 2 * MARGIN.beforeLabel, right: width.value - MARGIN.right,
  top: MARGIN.top, bottom: HEIGHT - MARGIN.bottom }));
const layout = computed(() => layOut(props.series, area.value, props.period, { values: valueTicks.value,
  dates: Math.max(2, Math.floor((area.value.right - area.value.left) / DATE_LABEL_WIDTH)) }));

const colorsOf = ({ color }: ChartSeries) => (color !== undefined && isHexColor(color) ? { '--ui-chart-color': color } : {});

const placeOf = ({ x, y }: PlacedPoint): string => `translate(${x} ${y})`;

/** A label at the edge of the drawing stays inside it. */
function anchorOf(x: number): 'start' | 'middle' | 'end' {
  const half = DATE_LABEL_WIDTH / 2;
  return x + half > width.value ? 'end' : x < half ? 'start' : 'middle';
}

const pointed = shallowRef<PlacedPoint>();
function point(event: PointerEvent): void {
  const box = (event.currentTarget as Element).getBoundingClientRect();
  pointed.value = nearestPoint(layout.value, event.clientX - box.left, event.clientY - box.top, REACH);
}
/** The point as it is placed now, gone with its series. */
const shown = computed(() => layout.value.series.flatMap(({ points }) => points)
  .find(({ point: { id } }) => id === pointed.value?.point.id));
/** On the side with more room. */
const tooltipStyle = computed(() => {
  const { x, y } = shown.value ?? { x: 0, y: 0 };
  return { top: `${y}px`, ...(x > width.value / 2 ? { right: `${width.value - x + TOOLTIP_OFFSET}px` }
    : { left: `${x + TOOLTIP_OFFSET}px` }) };
});
const CROSS = APART_SHAPE;
</script>

<template>
  <div v-bind="passed" class="ui-time-chart">
    <div ref="frame" class="ui-time-chart__frame">
      <svg class="ui-time-chart__drawing" role="img" :aria-label="label" :aria-describedby="descriptionId"
        :width="width" :height="HEIGHT" :viewBox="`0 0 ${width} ${HEIGHT}`" @pointermove="point" @pointerdown="point"
        @pointerleave="pointed = undefined">
        <g v-for="tick in layout.valueTicks" :key="tick.value">
          <line class="ui-time-chart__grid" :x1="area.left" :x2="area.right" :y1="tick.y" :y2="tick.y" />
          <text class="ui-time-chart__label" :x="area.left - MARGIN.beforeLabel" :y="tick.y" text-anchor="end"
            dominant-baseline="middle">{{ formatValue(tick.value) }}</text>
        </g>
        <g v-for="tick in layout.dateTicks" :key="tick.date">
          <line class="ui-time-chart__tick" :x1="tick.x" :x2="tick.x" :y1="area.bottom" :y2="area.bottom + 5" />
          <text class="ui-time-chart__label" :x="tick.x" :y="HEIGHT - MARGIN.beforeLabel" :text-anchor="anchorOf(tick.x)">
            {{ formatDate(tick.date) }}
          </text>
        </g>
        <g v-for="{ series: entry, line, points } in layout.series" :key="entry.key" :style="colorsOf(entry)">
          <polyline class="ui-time-chart__casing" :points="line" :stroke-dasharray="seriesStyle(entry.styleIndex).dash" />
          <polyline class="ui-time-chart__line" :points="line" :stroke-dasharray="seriesStyle(entry.styleIndex).dash" />
          <g v-for="placed in points" :key="placed.point.id" class="ui-time-chart__point"
            :class="`ui-time-chart__point--${placed.point.kind}`" :transform="placeOf(placed)">
            <path v-if="placed.point.kind === 'apart'" class="ui-time-chart__cross" :d="CROSS" />
            <template v-else>
              <path class="ui-time-chart__casing" :d="seriesStyle(entry.styleIndex).shape" />
              <circle v-if="placed.point.kind === 'marked'" class="ui-time-chart__mark" :r="MARK_RADIUS" />
              <path class="ui-time-chart__marker" :d="seriesStyle(entry.styleIndex).shape" />
            </template>
          </g>
        </g>
        <circle v-if="shown !== undefined" class="ui-time-chart__pointed" :cx="shown.x" :cy="shown.y" r="11" />
      </svg>
      <div v-if="shown !== undefined" class="ui-time-chart__tooltip" :style="tooltipStyle" aria-hidden="true">
        <span v-for="(text, index) in shown.point.description" :key="index">{{ text }}</span>
      </div>
    </div>
    <p :id="descriptionId" class="ui-time-chart__description">{{ description }}</p>
    <ul class="ui-time-chart__legend" :aria-label="legendLabel">
      <li v-for="entry in series" :key="entry.key">
        <UiChartMarker line :style-index="entry.styleIndex" :color="entry.color" /> {{ entry.label }}
      </li>
      <slot name="legend" />
    </ul>
  </div>
</template>

<style>
.ui-time-chart {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-2);
  min-width: 0;
}

/* The drawing follows the width of the frame, never the other way round. */
.ui-time-chart__frame {
  position: relative;
  min-width: 0;
}

.ui-time-chart__drawing {
  display: block;
  max-width: 100%;
  touch-action: pan-y;
}

.ui-time-chart__grid {
  stroke: var(--app-border);
}

.ui-time-chart__tick {
  stroke: var(--app-border-strong);
}

.ui-time-chart__label {
  fill: var(--app-text-muted);
  font-size: 12px;
  font-variant-numeric: tabular-nums;
}

.ui-time-chart__line,
.ui-time-chart__casing,
.ui-time-chart__cross,
.ui-time-chart__pointed {
  fill: none;
  stroke-linejoin: round;
}

.ui-time-chart__line {
  stroke: var(--ui-chart-color, var(--app-text));
  stroke-width: 2;
}

/* The colour of a store is free: a thin edge keeps a pale one visible on a light page and a dark one on a dark page. */
.ui-time-chart__casing {
  stroke: var(--app-text-muted);
  stroke-width: 3.5;
}

.ui-time-chart__marker {
  fill: var(--ui-chart-color, var(--app-text));
  stroke: var(--ui-chart-color, var(--app-text));
  stroke-width: 2;
}

/* In the colour of the text, for the colour of a store can be that of the page. */
.ui-time-chart__mark {
  fill: none;
  stroke: var(--app-text);
  stroke-width: 1.5;
}

.ui-time-chart__cross {
  stroke: var(--app-text-muted);
  stroke-width: 2;
}

.ui-time-chart__pointed {
  stroke: var(--app-focus);
  stroke-width: 2;
}

.ui-time-chart__tooltip {
  position: absolute;
  z-index: 1;
  display: flex;
  flex-direction: column;
  max-width: 50%;
  padding: var(--app-space-2) var(--app-space-3);
  overflow-wrap: anywhere;
  font-size: 0.8125rem;
  pointer-events: none;
  color: var(--app-text);
  background: var(--app-surface);
  border: 1px solid var(--app-border-strong);
  border-radius: var(--app-radius);
}

.ui-time-chart__description {
  margin: 0;
  font-size: 0.8125rem;
  color: var(--app-text-muted);
}

.ui-time-chart__legend {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-1) var(--app-space-4);
  margin: 0;
  padding: 0;
  list-style: none;
  font-size: 0.875rem;
}

.ui-time-chart__legend > li {
  overflow-wrap: anywhere;
}

/* SVG keeps its colours in forced colours, the page behind it does not. */
@media (forced-colors: active) {
  .ui-time-chart__grid,
  .ui-time-chart__tick,
  .ui-time-chart__casing,
  .ui-time-chart__mark,
  .ui-time-chart__cross {
    stroke: CanvasText;
  }

  .ui-time-chart__pointed {
    stroke: Highlight;
  }
}
</style>
