<script setup lang="ts">
import { computed, onMounted, onScopeDispose, ref, useId, watch } from 'vue';
import { revealHeading } from '@/shared/composables/revealHeading';
import { FormActions, FormStatus, useForm, useRoutedRecord } from '@/shared/form';
import { useFormat } from '@/shared/format';
import { enumKey, useText } from '@/shared/i18n';
import { UiButton } from '@/shared/ui';
import UnitFields from './UnitFields.vue';
import { NEW_UNIT, UNIT_RULES, unitBody, unitValues } from './unitForm';
import { loadUnit, updateUnit, type Unit } from './unitsApi';

/**
 * W07.1: the chosen unit, edited with MASTERDATA_WRITE, else shown as text. The slot takes what belongs to the unit
 * (its conversions, W07.2) and is there only while the unit is.
 */
const props = defineProps<{
  /** The unit as the address names it (`?unit=`). */
  unitParam: string;
  canWrite: boolean;
  /** Counts the changes of units and conversions on the page: the use count is read again. */
  revision: number;
  /** The user chose this unit on the page: its heading comes into view with the focus once it is shown (Q-UX-1). */
  chosenHere: boolean;
}>();
const emit = defineEmits<{ changed: [] }>();
defineSlots<{ default: (scope: { unit: Unit }) => unknown }>();
const { t } = useText();
const format = useFormat();
const headingId = useId();
const headingElement = ref<HTMLElement | null>(null);
const unit = ref<Unit>();
/** Leaving the unit cancels its requests, so a page left behind reports no failure. */
const leaving = new AbortController();
onScopeDispose(() => leaving.abort());

const record = useRoutedRecord({
  idParam: props.unitParam,
  reload: load,
  onGone: () => {
    form.reset();
    emit('changed');
  },
});

const form = useForm({
  id: 'unit',
  initial: NEW_UNIT,
  rules: UNIT_RULES,
  save: (values, { version }) => record.guard(() => updateUnit(record.id, { ...unitBody(values), version })),
  saved: (saved) => {
    unit.value = saved;
    emit('changed');
    return { values: unitValues(saved), version: saved.version };
  },
  reload: load,
});

async function load(): Promise<void> {
  const loaded = await record.load(() => loadUnit(record.id, leaving.signal));
  if (loaded !== undefined) {
    unit.value = loaded;
    form.load(unitValues(loaded), loaded.version);
  }
}

/**
 * The current state after a change on the page. A form without input follows what someone else changed meanwhile. One
 * with input keeps its values and its version, so that saving it is answered with the conflict instead of replacing
 * the other change unseen; only the use count is taken. An answer older than the state shown changes nothing.
 */
async function refresh(): Promise<void> {
  if (record.state.value !== 'ready') {
    return;
  }
  const current = await record.run(() => loadUnit(record.id, leaving.signal));
  if (current === undefined || unit.value === undefined || current.version < unit.value.version) {
    return;
  }
  if (form.dirty.value) {
    unit.value = { ...unit.value, usageCount: current.usageCount };
    return;
  }
  unit.value = current;
  form.rebase(unitValues(current), current.version);
}

/** Puts the focus on the unit's heading and brings it into view. */
function reveal(focusBefore: Element | null = document.activeElement): void {
  revealHeading(headingElement.value, focusBefore);
}

defineExpose({
  reveal,
  /** W07.4: the unit was deleted: its input is no change to ask about. */
  discardInput: () => form.reset(),
});

const heading = computed(() => (unit.value === undefined || record.unavailable.value ? t('web.units.unit.loading')
  : t('web.units.unit.heading', [unit.value.name])));

onMounted(async () => {
  const focusBefore = document.activeElement;
  await load();
  if (props.chosenHere) {
    reveal(focusBefore);
  }
});
watch(() => props.revision, refresh);
</script>

<template>
  <section class="unit-panel" :aria-labelledby="headingId">
    <h2 :id="headingId" ref="headingElement" class="unit-panel__heading" tabindex="-1">{{ heading }}</h2>
    <p v-if="record.gone.value" role="alert">{{ t('web.units.unit.notFound') }}</p>
    <div v-else-if="record.unavailable.value" class="unit-panel__failure">
      <span role="alert">{{ t('web.record.failed.text') }}</span>
      <UiButton variant="secondary" icon="reload" :label="t('web.record.failed.retry')" @click="record.retry()" />
    </div>
    <template v-else-if="unit !== undefined">
      <form v-if="canWrite" class="unit-panel__form" novalidate @submit.prevent="form.submit()">
        <UnitFields :form="form" />
        <FormStatus :form="form" />
        <FormActions :form="form" @cancel="form.reset()" />
      </form>
      <dl v-else class="unit-panel__facts">
        <dt>{{ t('web.units.unit.name') }}</dt>
        <dd>{{ unit.name }}</dd>
        <dt>{{ t('web.units.unit.namePlural') }}</dt>
        <dd>{{ unit.namePlural }}</dd>
        <dt>{{ t('web.units.unit.abbreviation') }}</dt>
        <dd>{{ unit.abbreviation }}</dd>
        <dt>{{ t('web.units.unit.kind') }}</dt>
        <dd>{{ t(enumKey('UnitKind', unit.kind)) }}</dd>
        <dt>{{ t('web.units.unit.decimals') }}</dt>
        <dd>{{ format.number(unit.decimals) }}</dd>
        <template v-if="unit.description !== undefined">
          <dt>{{ t('web.units.unit.description') }}</dt>
          <dd>{{ unit.description }}</dd>
        </template>
        <dt>{{ t('web.units.unit.active') }}</dt>
        <dd>{{ unit.active ? t('web.list.yes') : t('web.list.no') }}</dd>
      </dl>
      <p class="unit-panel__usage">
        {{ unit.usageCount === 0 ? t('web.units.unit.unused')
          : t('web.units.unit.used', [format.number(unit.usageCount)]) }}
      </p>
    </template>
  </section>
  <slot v-if="unit !== undefined && !record.unavailable.value" :unit="unit" />
</template>

<style scoped>
.unit-panel {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
  min-width: 0;
  padding: var(--app-space-4);
  background: var(--app-surface);
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
}

.unit-panel__heading {
  margin: 0;
  scroll-margin-top: var(--app-space-5);
  overflow-wrap: anywhere;
  font-size: 1.125rem;
}

.unit-panel__form {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
}

.unit-panel__failure {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--app-space-3);
}

.unit-panel__facts {
  display: grid;
  grid-template-columns: max-content 1fr;
  gap: var(--app-space-1) var(--app-space-4);
  margin: 0;
}

.unit-panel__facts dt {
  color: var(--app-text-muted);
}

.unit-panel__facts dd {
  margin: 0;
  overflow-wrap: anywhere;
}

.unit-panel__usage {
  margin: 0;
  color: var(--app-text-muted);
  font-size: 0.875rem;
}
</style>
