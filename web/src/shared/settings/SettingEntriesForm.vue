<script setup lang="ts">
import { computed } from 'vue';
import { keepingFocus } from '@/shared/composables/focusReturn';
import { confirmDiscard, useStoredMessages } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { ReferenceFailure } from '@/shared/record';
import { UiButton, UiMessage } from '@/shared/ui';
import SecretSettingField from './SecretSettingField.vue';
import SettingField from './SettingField.vue';
import type { SettingGroup } from './settingGroups';
import SettingTable from './SettingTable.vue';
import { settingFieldId, type SettingEntries, type SettingEntry } from './useSettingEntries';

/**
 * FM-SET, W23.4: the settings of a page (from `useSettingEntries`) as a form: one field per setting, the message of
 * the page and the buttons "discard changes" and "save" (shown when the user may change one of them). Settings the
 * user may not change are shown read-only.
 * `groups` splits a longer page into parts with headings of their own; a setting in none of them is shown after them under
 * `legend`, never left out. The slot `after-<id>` stands at the end of a group: a note, an action of its own (its
 * button must not be a submit button).
 * While the settings are not there nothing of the form is shown, slots included: it says that they are loading, or that
 * this failed, with "try again". `waiting`: the choices of a setting are still loading.
 */
const props = withDefaults(defineProps<{
  settings: SettingEntries;
  legend: string;
  groups?: readonly SettingGroup[];
  waiting?: boolean;
}>(), { groups: () => [], waiting: false });
defineSlots<Record<`after-${string}`, () => unknown>>();
const { t } = useText();
const stored = useStoredMessages();
const changeable = computed(() => props.settings.entries.value
  .some((entry) => entry.setting.changeable));

interface ShownGroup {
  id: string;
  legend: string;
  table?: string | undefined;
  entries: readonly SettingEntry[];
}

/** Has no slot: no page can name it. */
const REST = 'rest';
const parts = computed<ShownGroup[]>(() => {
  const all = props.settings.entries.value;
  const grouped = props.groups.map(({ id, legend, table, keys }): ShownGroup => ({ id, legend, table,
    entries: all.filter((entry) => keys.includes(entry.setting.key)) }));
  const rest = all.filter((entry) => !props.groups.some(({ keys }) => keys.includes(entry.setting.key)));
  return rest.length > 0 || grouped.length === 0
    ? [...grouped, { id: REST, legend: props.legend, entries: rest }] : grouped;
});

/** "Try again" goes when the settings are there: the focus is in the first field, without one on the heading (Q-UX-1). */
const loadedSettings = computed(() => ({ failed: props.settings.failed, loading: props.settings.loading,
  load: () => keepingFocus(() => props.settings.load()) }));
const firstField = computed(() => settingFieldId(props.settings.entries.value
  .find(({ setting }) => setting.changeable)?.setting.key ?? ''));

async function discard(): Promise<void> {
  if (await confirmDiscard()) {
    await props.settings.discard();
  }
}

function submit(): void {
  void props.settings.save();
}
</script>

<template>
  <ReferenceFailure :list="loadedSettings" :text="t('web.settings.loadFailed')" :next-field="firstField" />
  <p v-if="!settings.failed.value && (settings.loading.value || waiting)" role="status">
    {{ t('web.settings.loading') }}
  </p>
  <form v-else-if="settings.entries.value.length > 0" class="setting-entries" novalidate @submit.prevent="submit">
    <fieldset v-for="part in parts" :key="part.id" class="setting-entries__group">
      <legend class="setting-entries__legend">{{ part.legend }}</legend>
      <SettingTable v-if="part.table !== undefined" :entries="part.entries" :label="part.legend" :head="part.table"
        @input="settings.setInput" @reset="settings.resetToDefault" />
      <template v-for="entry in part.table === undefined ? part.entries : []" :key="entry.setting.key">
        <SecretSettingField v-if="entry.setting.secret" :entry="entry" :readonly="!entry.setting.changeable"
          @secret-input="settings.setSecretInput(entry.setting.key, $event)"
          @delete="settings.deleteSecret(entry.setting.key)" />
        <SettingField v-else :entry="entry" :readonly="!entry.setting.changeable"
          @input="settings.setInput(entry.setting.key, $event)" @reset="settings.resetToDefault(entry.setting.key)" />
      </template>
      <slot :name="`after-${part.id}`" />
    </fieldset>
    <div :id="settings.statusId" class="setting-entries__status" tabindex="-1" aria-live="polite">
      <UiMessage v-if="settings.message.value !== undefined" :tone="settings.message.value.tone">
        {{ stored.text(settings.message.value) }}
      </UiMessage>
    </div>
    <div v-if="changeable" class="setting-entries__actions">
      <UiButton variant="secondary" :label="t('web.settings.discard')" :disabled="!settings.dirty.value"
        @click="discard" />
      <UiButton type="submit" :label="t('web.settings.save')" :busy="settings.busy.value" />
    </div>
  </form>
</template>

<style scoped>
.setting-entries {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
  max-width: 48rem;
}

.setting-entries__group {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-5);
  min-width: 0; /* a fieldset is as wide as its content otherwise: a table would push the page aside */
  margin: 0;
  padding: var(--app-space-4);
  background: var(--app-surface);
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
}

.setting-entries__legend {
  padding: 0 var(--app-space-2);
  font-weight: 600;
}

.setting-entries__status:empty {
  display: none;
}

.setting-entries__actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: var(--app-space-2);
}
</style>
