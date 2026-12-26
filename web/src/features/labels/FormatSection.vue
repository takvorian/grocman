<script setup lang="ts">
import { computed, useId } from 'vue';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { ReferenceFailure, SectionHead } from '@/shared/record';
import { UiDecimalField, UiSelectField } from '@/shared/ui';
import { FORMAT_FIELD, type FormatChoice } from './formatChoice';
import { placesPerSheet } from '@/shared/labels';
import { LabelsRoute } from './routeNames';
import { useFormatText } from './useFormatText';

/** W27.2: the label format with its measures, and the first free label of a sheet that was used in part. */
const props = defineProps<{ choice: FormatChoice }>();
const { t } = useText();
const format = useFormat();
const words = useFormatText();
const headingId = useId();
const { formats, offered, formatId, startText } = props.choice;

const chosen = computed(() => props.choice.format.value);
const formatErrors = computed(() => (props.choice.gone.value
  ? [{ code: 'GONE', message: t('web.labels.format.gone') }] : []));
const last = computed(() => (chosen.value === undefined ? 1 : placesPerSheet(chosen.value)));
const startErrors = computed(() => (chosen.value === undefined || props.choice.start.value !== undefined ? []
  : [{ code: 'START', message: t('web.labels.format.startInvalid', [format.number(last.value)]) }]));
const isEmpty = computed(() => formats.records.value !== undefined && offered.value.length === 0);
</script>

<template>
  <section class="format-section" :aria-labelledby="headingId">
    <SectionHead :id="headingId" :title="t('web.labels.format.title')">
      <RouterLink :to="{ name: LabelsRoute.FORMATS }">{{ t('web.labels.format.manage') }}</RouterLink>
    </SectionHead>
    <ReferenceFailure :list="formats" :text="t('web.labels.format.failed')" :next-field="FORMAT_FIELD" />
    <p v-if="isEmpty" role="status">{{ t('web.labels.format.none') }}</p>
    <div class="format-section__fields">
      <UiSelectField :id="FORMAT_FIELD" v-model="formatId" class="format-section__choice" :label="t('web.labels.format.choice')"
        :options="offered.map(({ id, name }) => ({ value: String(id), label: name }))"
        :placeholder="formatId === '' ? t('web.labels.format.choose') : undefined" :errors="formatErrors" />
      <UiDecimalField id="labels-start" v-model="startText" :label="t('web.labels.format.start')" :fraction-digits="0"
        :min="1" :max="last" :hint="t('web.labels.format.startHint')" :errors="startErrors" />
    </div>
    <dl v-if="chosen !== undefined" class="format-section__measures">
      <div><dt>{{ t('web.labels.format.sheet') }}</dt><dd>{{ words.sheet(chosen) }}</dd></div>
      <div><dt>{{ t('web.labels.format.divisionTitle') }}</dt><dd>{{ words.division(chosen) }}</dd></div>
      <div><dt>{{ t('web.labels.format.label') }}</dt><dd>{{ words.label(chosen) }}</dd></div>
      <div><dt>{{ t('web.labels.format.code') }}</dt><dd>{{ words.code(chosen) }}</dd></div>
      <div><dt>{{ t('web.labels.format.textTitle') }}</dt><dd>{{ words.text(chosen) }}</dd></div>
    </dl>
  </section>
</template>

<style scoped>
.format-section {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
  padding: var(--app-space-4);
  background: var(--app-surface);
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
}

.format-section > p {
  margin: 0;
}

.format-section__fields {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 14rem), 1fr));
  gap: var(--app-space-3);
  align-items: start;
}

.format-section__measures {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-2) var(--app-space-5);
  margin: 0;
}

.format-section__measures dt {
  color: var(--app-text-muted);
  font-size: 0.875rem;
}

.format-section__measures dd {
  margin: 0;
}
</style>
