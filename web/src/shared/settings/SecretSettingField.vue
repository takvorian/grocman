<script setup lang="ts">
import { computed, nextTick } from 'vue';
import { useText } from '@/shared/i18n';
import { FieldErrors, UiButton, UiTextField } from '@/shared/ui';
import { settingFieldId, type SettingEntry } from './useSettingEntries';

/**
 * W23.4, Q-SEC-9: a secret is never shown, only "stored" or "not stored". "Change" opens an input for a new value
 * (saved with the page), "Delete" removes the stored secret after a question; leaving it alone sends nothing, which
 * keeps it. The input is a password field the browser neither fills in nor remembers.
 */
const props = defineProps<{ entry: SettingEntry; readonly: boolean }>();
const emit = defineEmits<{ secretInput: [value: string | undefined]; delete: [] }>();
const { t } = useText();

const id = computed(() => settingFieldId(props.entry.setting.key));
const statusId = computed(() => `${id.value}-status`);
const label = computed(() => t(props.entry.texts.label));
const stored = computed(() => props.entry.setting.stored);
const editing = computed(() => props.entry.secretInput !== undefined);
const value = computed({
  get: () => props.entry.secretInput ?? '',
  set: (next: string) => emit('secretInput', next),
});

async function startChange(): Promise<void> {
  emit('secretInput', '');
  await nextTick();
  document.getElementById(id.value)?.focus();
}
</script>

<template>
  <div class="secret-field" role="group" :aria-labelledby="`${id}-label`" tabindex="-1" data-focus-home>
    <span :id="`${id}-label`" class="secret-field__label">{{ label }}</span>
    <p :id="statusId" class="secret-field__status">
      {{ stored ? t('web.settings.secret.stored') : t('web.settings.secret.notStored') }}
    </p>
    <small class="secret-field__help">{{ t(entry.texts.help) }}</small>
    <template v-if="!readonly">
      <div v-if="editing" class="secret-field__input">
        <UiTextField :id="id" v-model="value" type="password" autocomplete="new-password" :spellcheck="false"
          autocapitalize="off" :label="t('web.settings.secret.newValue', [label])" :errors="entry.errors"
          :hint="t('web.settings.secret.newValueHint')" />
        <UiButton variant="secondary" :label="t('web.settings.secret.cancelChange')"
          @click="emit('secretInput', undefined)" />
      </div>
      <div v-else class="secret-field__actions">
        <UiButton variant="secondary" icon="edit" :aria-describedby="statusId"
          :label="stored ? t('web.settings.secret.change') : t('web.settings.secret.enter')" @click="startChange" />
        <UiButton v-if="stored" variant="secondary" icon="delete" :aria-describedby="statusId"
          :label="t('web.settings.secret.delete')" @click="emit('delete')" />
      </div>
      <FieldErrors v-if="!editing" :id="`${id}-errors`" :errors="entry.errors" />
    </template>
  </div>
</template>

<style scoped>
.secret-field {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-1);
  max-width: 32rem;
}

.secret-field__label {
  font-size: 0.875rem;
  color: var(--app-text-muted);
}

.secret-field__status {
  margin: 0;
  font-weight: 600;
}

.secret-field__help {
  color: var(--app-text-muted);
  font-size: 0.8125rem;
}

.secret-field__input,
.secret-field__actions {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  gap: var(--app-space-2);
}

.secret-field__input > :first-child {
  flex: 1 1 14rem;
}
</style>
