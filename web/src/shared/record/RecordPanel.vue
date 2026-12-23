<script setup lang="ts" generic="R, V extends object">
import { computed, useId, useTemplateRef, watchPostEffect } from 'vue';
import { FormActions, FormStatus } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { UiButton } from '@/shared/ui';
import RecordMessage from './RecordMessage.vue';
import type { RecordPanelState } from './recordPanel';

/**
 * W07.1, W08.1: the chosen record beside its list (`useRecordPanel`): its heading, then the form with `canWrite`, else
 * the facts as text (slot `facts`: `<dt>`/`<dd>` pairs), then the slot `beside` for what is not saved with the form
 * (the logo of a store, changed with `panel.change`, whose refusal is said above it), then the slot `usage`, a sentence
 * on where it is used. A record that is gone or could not be loaded says so instead.
 */
const props = defineProps<{
  panel: RecordPanelState<R, V>;
  canWrite: boolean;
  /** "Unit “Gram”". */
  title: (record: R) => string;
  /** The heading while there is no record to name ("Unit"). */
  untitled: string;
  /** "This unit no longer exists." */
  notFound: string;
}>();
defineSlots<{
  fields: () => unknown;
  facts: (scope: { record: R }) => unknown;
  beside?: (scope: { record: R }) => unknown;
  usage?: (scope: { record: R }) => unknown;
}>();
const { t } = useText();
const headingId = useId();
const headingElement = useTemplateRef<HTMLElement>('headingElement');
const { form, routed, record, heading } = props.panel;
watchPostEffect(() => {
  heading.value = headingElement.value;
});
const text = computed(() => (record.value === undefined || routed.unavailable.value ? props.untitled
  : props.title(record.value)));
</script>

<template>
  <section class="record-panel" :aria-labelledby="headingId">
    <h2 :id="headingId" ref="headingElement" class="record-panel__heading" tabindex="-1">{{ text }}</h2>
    <p v-if="routed.gone.value" role="alert">{{ notFound }}</p>
    <div v-else-if="routed.unavailable.value" class="record-panel__failure">
      <span role="alert">{{ t('web.record.failed.text') }}</span>
      <UiButton variant="secondary" icon="reload" :label="t('web.record.failed.retry')" @click="routed.retry()" />
    </div>
    <template v-else-if="record !== undefined">
      <form v-if="canWrite" class="record-panel__form" novalidate @submit.prevent="panel.submit()">
        <slot name="fields" />
        <FormStatus :form="form" />
        <FormActions :form="form" @cancel="form.reset()" />
      </form>
      <dl v-else class="record-panel__facts"><slot name="facts" :record="record" /></dl>
      <RecordMessage :changes="panel.besideMessage" />
      <slot name="beside" :record="record" />
      <p v-if="$slots.usage" class="record-panel__usage"><slot name="usage" :record="record" /></p>
    </template>
  </section>
</template>

<style scoped>
.record-panel {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
  min-width: 0;
  padding: var(--app-space-4);
  background: var(--app-surface);
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
}

.record-panel__heading {
  margin: 0;
  scroll-margin-top: var(--app-space-5);
  overflow-wrap: anywhere;
  font-size: 1.125rem;
}

.record-panel__form {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
}

.record-panel__failure {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--app-space-3);
}

.record-panel__facts {
  display: grid;
  grid-template-columns: max-content minmax(0, 1fr);
  gap: var(--app-space-1) var(--app-space-4);
  margin: 0;
}

.record-panel__facts :slotted(dt) {
  color: var(--app-text-muted);
}

.record-panel__facts :slotted(dd) {
  margin: 0;
  overflow-wrap: anywhere;
}

.record-panel__usage {
  margin: 0;
  color: var(--app-text-muted);
  font-size: 0.875rem;
}
</style>
