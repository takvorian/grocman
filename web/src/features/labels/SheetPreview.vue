<script setup lang="ts">
import { computed, nextTick, ref, useId, useTemplateRef, watch } from 'vue';
import { keepingFocus } from '@/shared/composables/focusReturn';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { UiButton } from '@/shared/ui';
import LabelPicture from './LabelPicture.vue';
import type { LabelFormat, LabelPreview } from './labelsApi';
import { emptySheet, placesOf, runsOf, type Place, type PlaceRun } from './places';

/**
 * W27.3: the sheets as they will be printed, one at a time in the true aspect ratio, and the same in words. On the first
 * sheet every label is a button that makes it the start position (W27.2): one stop with Tab, the arrow keys, Home and End
 * lead from label to label.
 */
const props = defineProps<{ format: LabelFormat; start: number; preview: LabelPreview | undefined;
  /** The names of the products by id. */
  names: ReadonlyMap<number, string>; loading: boolean }>();
const emit = defineEmits<{ start: [position: number] }>();
const { t } = useText();
const formats = useFormat();
const headingId = useId();
const paper = useTemplateRef<HTMLElement>('paper');

const sheets = computed(() => props.preview?.sheets ?? [emptySheet(props.format, props.start)]);
const wanted = ref(0);
/** The list became shorter: the last sheet there is. */
const index = computed(() => Math.min(wanted.value, sheets.value.length - 1));
const sheet = computed(() => sheets.value[index.value]!);
const isFirst = computed(() => index.value === 0);
const places = computed(() => placesOf(props.format, sheet.value));
const runs = computed(() => runsOf(places.value));

/** The label Tab leads to; the arrow keys move it. */
const current = ref(props.start);
watch(() => [props.start, props.format], () => {
  current.value = props.start;
});

/** Q-UX-1: on the first and last sheet the pressed button is disabled. */
function goTo(target: number): void {
  void keepingFocus(() => {
    wanted.value = target;
  });
}

const percent = (part: number, whole: number): string => `${(part / whole) * 100}%`;
function boxOf(place: Place) {
  const { pageWidth, pageHeight, labelWidth, labelHeight } = props.format;
  return { left: percent(place.x, pageWidth), top: percent(place.y, pageHeight), width: percent(labelWidth, pageWidth),
    height: percent(labelHeight, pageHeight) };
}

const nameOf = (productId: number | undefined): string => (productId === undefined ? ''
  : props.names.get(productId) ?? '');
const printed = (label: Place['label']): string => (label?.lines ?? []).map(({ text }) => text).join(' ');

/** Then the text is not worth saying twice. */
const showsName = (label: Place['label']): boolean => printed(label) === nameOf(label?.productId);

function describe({ position, row, column, state, label }: Place): string {
  const where = [position, row, column].map((number) => formats.number(number));
  switch (state) {
    case 'label':
      return showsName(label) ? t('web.labels.sheet.placeName', [...where, nameOf(label?.productId)])
        : t('web.labels.sheet.placeLabel', [...where, nameOf(label?.productId), printed(label)]);
    case 'skipped':
      return t('web.labels.sheet.placeSkipped', where);
    default:
      return t('web.labels.sheet.placeFree', where);
  }
}

const directionOf = ({ label }: PlaceRun): 'rtl' | undefined =>
  (label?.lines.some(({ rightToLeft }) => rightToLeft) === true ? 'rtl' : undefined);
function rangeOf({ from, to }: PlaceRun): string {
  return from === to ? t('web.labels.sheet.one', [formats.number(from)])
    : t('web.labels.sheet.range', [formats.number(from), formats.number(to)]);
}

/** How far each key leads. */
function stepOf(key: string): number | undefined {
  const { columns } = props.format;
  const steps: Record<string, number> = { ArrowRight: 1, ArrowLeft: -1, ArrowDown: columns, ArrowUp: -columns,
    Home: 1 - current.value, End: places.value.length - current.value };
  return steps[key];
}

async function move(event: KeyboardEvent): Promise<void> {
  const step = event.ctrlKey || event.altKey || event.metaKey ? undefined : stepOf(event.key);
  if (step === undefined) {
    return;
  }
  event.preventDefault();
  const target = current.value + step;
  if (target >= 1 && target <= places.value.length) {
    current.value = target;
    await nextTick();
    paper.value?.querySelector<HTMLElement>(`[data-position="${target}"]`)?.focus();
  }
}

function choose(position: number): void {
  current.value = position;
  emit('start', position);
}
</script>

<template>
  <section class="sheet-preview" :aria-labelledby="headingId" tabindex="-1" data-focus-home>
    <div class="sheet-preview__head">
      <h2 :id="headingId" class="sheet-preview__title">
        {{ t('web.labels.sheet.title', [formats.number(index + 1), formats.number(sheets.length)]) }}
      </h2>
      <div v-if="sheets.length > 1" class="sheet-preview__pager">
        <UiButton variant="quiet" icon="previousPage" :aria-label="t('web.labels.sheet.previous')" :disabled="isFirst"
          @click="goTo(index - 1)" />
        <UiButton variant="quiet" icon="nextPage" :aria-label="t('web.labels.sheet.next')"
          :disabled="index >= sheets.length - 1" @click="goTo(index + 1)" />
      </div>
    </div>
    <p class="sheet-preview__summary" role="status">
      {{ t('web.labels.sheet.summary', [formats.number(index + 1), formats.number(sheet.labels.length),
        formats.number(sheet.skipped), formats.number(sheet.free)]) }}
    </p>
    <div ref="paper" class="sheet-preview__paper" :class="{ 'sheet-preview__paper--loading': loading }"
      :role="isFirst ? 'group' : undefined" :aria-label="isFirst ? t('web.labels.sheet.chooseStart') : undefined"
      :aria-hidden="isFirst ? undefined : 'true'" :aria-busy="loading ? 'true' : 'false'"
      :style="{ '--sheet-ratio': props.format.pageWidth / props.format.pageHeight }" @keydown="move">
      <component :is="isFirst ? 'button' : 'div'" v-for="place in places" :key="place.position"
        class="sheet-preview__place" :class="[`sheet-preview__place--${place.state}`,
          { 'sheet-preview__place--border': props.format.showBorder, 'sheet-preview__place--start': isFirst
            && place.position === start }]"
        :style="boxOf(place)" :type="isFirst ? 'button' : undefined" :data-position="place.position"
        :tabindex="isFirst ? (place.position === current ? 0 : -1) : undefined"
        :aria-pressed="isFirst ? place.position === start : undefined"
        :aria-label="isFirst ? describe(place) : undefined" @click="isFirst && choose(place.position)">
        <LabelPicture :format="props.format" :code="preview" :place="place" />
      </component>
    </div>
    <p v-if="isFirst" class="sheet-preview__hint">{{ t('web.labels.sheet.startHint') }}</p>
    <details class="sheet-preview__words" :open="!isFirst || undefined">
      <summary>{{ t('web.labels.sheet.inWords') }}</summary>
      <ul>
        <li v-for="run in runs" :key="run.from">
          {{ rangeOf(run) }}
          <template v-if="run.state === 'label'">
            <bdi>{{ nameOf(run.productId) }}</bdi>
            <template v-if="!showsName(run.label)">
              – {{ t('web.labels.sheet.printed') }} <bdi :dir="directionOf(run)">{{ printed(run.label) }}</bdi>
            </template>
          </template>
          <template v-else>
            {{ run.state === 'skipped' ? t('web.labels.sheet.skippedRun') : t('web.labels.sheet.freeRun') }}
          </template>
        </li>
      </ul>
    </details>
  </section>
</template>

<style scoped>
.sheet-preview {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
  min-width: 0;
  padding: var(--app-space-4);
  background: var(--app-surface);
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
}

.sheet-preview__head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: var(--app-space-2);
}

.sheet-preview__title {
  margin: 0;
  font-size: 1.125rem;
}

.sheet-preview__summary,
.sheet-preview__hint {
  margin: 0;
  color: var(--app-text-muted);
  font-size: 0.875rem;
}

/* Paper is white and ink black, in the dark scheme too. The sheet is never higher than a window shows. */
.sheet-preview__paper {
  position: relative;
  width: 100%;
  max-width: min(34rem, calc(44rem * var(--sheet-ratio)));
  aspect-ratio: var(--sheet-ratio);
  margin-inline: auto;
  overflow: hidden;
  background: var(--app-paper);
  border: 1px solid var(--app-border-strong);
  color: #1d1d24;
}

.sheet-preview__paper--loading {
  opacity: 0.6;
}

.sheet-preview__place {
  position: absolute;
  display: block;
  margin: 0;
  padding: 0;
  background: var(--app-paper);
  border: 0;
  border-radius: 0;
  outline: 1px dashed var(--app-paper-line);
  outline-offset: -1px;
}

button.sheet-preview__place {
  cursor: pointer;
}

.sheet-preview__place--label {
  outline: 1px solid var(--app-paper-line);
}

.sheet-preview__place--border {
  outline: 1px solid #55556a;
}

.sheet-preview__place--skipped {
  background: repeating-linear-gradient(135deg, #e6e6ec 0 0.4rem, #f4f4f7 0.4rem 0.8rem);
}

.sheet-preview__place--start {
  z-index: 1;
  outline: 2px solid #7a3e8e;
  outline-offset: -2px;
}

button.sheet-preview__place:hover {
  background-color: #f1e8f4;
}

.sheet-preview__place:focus-visible {
  z-index: 2;
  outline: 3px solid #7a3e8e;
  outline-offset: -1px;
}

.sheet-preview__words {
  font-size: 0.875rem;
}

.sheet-preview__words > ul {
  margin: var(--app-space-2) 0 0;
  padding-inline-start: var(--app-space-5);
  overflow-wrap: anywhere;
}
</style>
