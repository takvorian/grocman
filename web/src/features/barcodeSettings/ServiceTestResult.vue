<script setup lang="ts">
import { computed, useId } from 'vue';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { SHORTEST_HIDDEN } from './limits';
import { partsOf, readableAnswer } from './rawAnswer';
import type { BarcodeService, ServiceTest } from './servicesApi';
import { outcomeText, suggestionLines, valueLines } from './testResult';

/**
 * W23.3, FM-BC-6: the outcome of a test in one sentence, which screen readers hear as well, then what was read from the
 * answer and beside it the raw answer in a region that scrolls in itself. While the next test runs the last result
 * stays, so nothing jumps.
 */
const props = defineProps<{
  service: BarcodeService;
  running: boolean;
  result: { barcode: string; test: ServiceTest } | undefined;
}>();
const { t } = useText();
const format = useFormat();
const id = useId();

/** What the server puts in place of a credential (backend `SecretMask`). */
const HIDDEN = '***';

const test = computed(() => props.result?.test);
const values = computed(() => (test.value === undefined ? [] : valueLines(props.service, test.value, t)));
const suggestion = computed(() => (test.value?.suggestion === undefined ? []
  : suggestionLines(test.value.suggestion, t, format)));
const raw = computed(() => test.value?.raw);
const readable = computed(() => readableAnswer(raw.value?.body ?? ''));
const parts = computed(() => partsOf(readable.value.text));
const status = computed(() => {
  if (props.running) {
    return t('web.barcodeSettings.test.running');
  }
  return props.result === undefined ? '' : outcomeText(props.result.barcode, props.result.test, t);
});
</script>

<template>
  <p class="test-result__outcome" role="status">{{ status }}</p>
  <div v-if="test !== undefined" class="test-result" :class="{ 'test-result--outdated': running }" :aria-busy="running">
    <div class="test-result__column">
      <section :aria-labelledby="`${id}-values`">
        <h3 :id="`${id}-values`" class="test-result__heading">{{ t('web.barcodeSettings.test.values') }}</h3>
        <p v-if="values.length === 0" class="test-result__note">{{ t('web.barcodeSettings.test.valuesNone') }}</p>
        <dl v-else class="test-result__lines">
          <template v-for="line in values" :key="line.label">
            <dt>{{ line.label }}<code v-if="line.path !== undefined" class="test-result__path">{{ line.path }}</code></dt>
            <dd v-if="line.value !== undefined">{{ line.value }}</dd>
            <dd v-else class="test-result__missing">{{ t('web.barcodeSettings.test.valueMissing') }}</dd>
          </template>
        </dl>
      </section>
      <section v-if="suggestion.length > 0" :aria-labelledby="`${id}-suggestion`">
        <h3 :id="`${id}-suggestion`" class="test-result__heading">{{ t('web.barcodeSettings.test.suggestion') }}</h3>
        <dl class="test-result__lines">
          <template v-for="line in suggestion" :key="line.label">
            <dt>{{ line.label }}</dt>
            <dd>{{ line.value }}</dd>
          </template>
        </dl>
      </section>
    </div>
    <section class="test-result__column test-result__column--answer" :aria-labelledby="`${id}-raw`">
      <h3 :id="`${id}-raw`" class="test-result__heading">{{ t('web.barcodeSettings.test.raw') }}</h3>
      <p v-if="raw === undefined" class="test-result__note">{{ t('web.barcodeSettings.test.rawNone') }}</p>
      <template v-else>
        <p class="test-result__note">
          {{ t('web.barcodeSettings.test.rawStatus', [String(raw.status), HIDDEN, format.number(SHORTEST_HIDDEN)]) }}
          <template v-if="raw.truncated">{{ t('web.barcodeSettings.test.rawTruncated') }}</template>
          <template v-if="readable.asSent">{{ t('web.barcodeSettings.test.rawAsSent') }}</template>
        </p>
        <p v-if="readable.text.trim() === ''" class="test-result__note">{{ t('web.barcodeSettings.test.rawEmpty') }}</p>
        <pre v-else class="test-result__raw" tabindex="0" role="region" :aria-labelledby="`${id}-raw`"><span
          v-for="(part, index) in parts" :key="index" class="test-result__part">{{ part }}</span></pre>
      </template>
    </section>
  </div>
</template>

<style scoped>
.test-result__outcome {
  min-height: 1.5em;
  margin: 0;
  font-weight: 600;
  overflow-wrap: anywhere;
}

.test-result {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 18rem), 1fr));
  gap: var(--app-space-4);
}

.test-result--outdated {
  opacity: 0.6;
}

.test-result__column {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
  min-width: 0;
}

/* stays beside the values while a long list of them scrolls */
.test-result__column--answer {
  position: sticky;
  top: 0;
  align-self: start;
}

.test-result__heading {
  margin: 0 0 var(--app-space-2);
  font-size: 1rem;
}

.test-result__column > .test-result__heading {
  margin-bottom: 0;
}

.test-result__note {
  margin: 0;
  color: var(--app-text-muted);
  font-size: 0.875rem;
}

.test-result__lines {
  display: grid;
  grid-template-columns: minmax(0, 2fr) minmax(0, 3fr);
  gap: var(--app-space-2) var(--app-space-3);
  margin: 0;
}

.test-result__lines dt {
  color: var(--app-text-muted);
  overflow-wrap: anywhere;
}

.test-result__path {
  display: block;
  font-size: 0.8125rem;
}

.test-result__lines dd {
  margin: 0;
  overflow-wrap: anywhere;
}

.test-result__lines .test-result__missing {
  color: var(--app-text-muted);
  font-style: italic;
}

/* the answer of a service can have thousands of lines: it scrolls here, not the dialog */
.test-result__raw {
  max-height: 24rem;
  margin: 0;
  padding: var(--app-space-3);
  overflow: auto;
  font-size: 0.8125rem;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  background: var(--app-background);
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
}

.test-result__part {
  display: block;
}
</style>
