<script setup lang="ts">
import { computed } from 'vue';
import { confirmDiscard, useStoredMessages } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { UiButton, UiMessage } from '@/shared/ui';
import SecretSettingField from './SecretSettingField.vue';
import SettingField from './SettingField.vue';
import type { SettingEntries } from './useSettingEntries';

/**
 * FM-SET, W23.4: the settings of a page (from `useSettingEntries`) as a form: one field per setting, the message of
 * the page and the buttons "discard changes" and "save" (shown when the user may change one of them). Settings the
 * user may not change are shown read-only.
 */
const props = defineProps<{ settings: SettingEntries; legend: string }>();
const { t } = useText();
const stored = useStoredMessages();
const changeable = computed(() => props.settings.entries.value
  .some((entry) => entry.setting.changeable));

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
  <form class="setting-entries" novalidate @submit.prevent="submit">
    <fieldset class="setting-entries__group">
      <legend class="setting-entries__legend">{{ legend }}</legend>
      <template v-for="entry in settings.entries.value" :key="entry.setting.key">
        <SecretSettingField v-if="entry.setting.secret" :entry="entry" :readonly="!entry.setting.changeable"
          @secret-input="settings.setSecretInput(entry.setting.key, $event)"
          @delete="settings.deleteSecret(entry.setting.key)" />
        <SettingField v-else :entry="entry" :readonly="!entry.setting.changeable"
          @input="settings.setInput(entry.setting.key, $event)" @reset="settings.resetToDefault(entry.setting.key)" />
      </template>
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
