<script setup lang="ts">
import { computed, onMounted } from 'vue';
import { usePreferencesStore } from '@/app/stores/preferences';
import { useSessionStore } from '@/app/stores/session';
import { enumKey, textKey, useText } from '@/shared/i18n';
import { ReferenceFailure, useReferenceList } from '@/shared/record';
import { settingFieldId, SettingEntriesForm, useSettingEntries } from '@/shared/settings';
import { UiMessage, UiPageHeader, type ChoiceOption } from '@/shared/ui';
import LabelFormatsSection from './LabelFormatsSection.vue';
import { DEFAULT_FORMAT_SETTING, loadAllFormats } from './labelsApi';
import { LabelsRoute } from './routeNames';
import { ScanGuard } from '@/shared/scan';
import { SETTING_TEXTS } from './settingTexts';

/**
 * W23.1 "Etiketten", W27.5: the default format and the label formats. The tab needs SETTINGS_ADMIN; the formats are master
 * data with permissions of their own, and without them neither they nor their names can be read.
 */
const NONE = '0';
const { t } = useText();
const session = useSessionStore();
const preferences = usePreferencesStore();
const canRead = computed(() => session.holdsAny(['MASTERDATA_READ', 'MASTERDATA_WRITE']));
const canWrite = computed(() => session.holdsAny(['MASTERDATA_WRITE']));

const formats = useReferenceList((signal) => (canRead.value ? loadAllFormats(signal) : Promise.resolve([])));
const settings = useSettingEntries({
  include: ({ key }) => key === DEFAULT_FORMAT_SETTING,
  texts: SETTING_TEXTS,
  choices: { [DEFAULT_FORMAT_SETTING]: defaultChoices },
  applied: (answer) => preferences.applySettings(answer),
});
onMounted(() => settings.load());

/** The active formats; the one that is set or chosen stays named when it is inactive or deleted: it then counts as none. */
function defaultChoices(named: readonly string[]): ChoiceOption[] {
  const records = formats.records.value ?? [];
  const missing = [...new Set(named)].filter((id) => id !== NONE && !records.some((format) => String(format.id) === id));
  return [
    { value: NONE, label: t('web.labels.default.none') },
    ...records.filter(({ id, active }) => active || named.includes(String(id))).map(({ id, name, active }) =>
      ({ value: String(id), label: active ? name : t('web.labels.default.inactive', [name]) })),
    ...missing.map((value) => ({ value, label: t('web.labels.default.deleted') })),
  ];
}
const isReady = computed(() => !settings.loading.value && formats.records.value !== undefined);
</script>

<template>
  <UiPageHeader :title="t('web.settings.tab.labels')" />
  <UiMessage v-if="!canRead" tone="info">
    {{ t('web.labels.default.notReadable', [t(enumKey('Permission', 'MASTERDATA_READ'))]) }}
  </UiMessage>
  <div v-else class="label-settings">
    <ScanGuard :text="textKey('web.labels.scan.elsewhere')" />
    <ReferenceFailure :list="formats" :text="t('web.labels.default.failed')"
      :next-field="settingFieldId(DEFAULT_FORMAT_SETTING)" />
    <SettingEntriesForm v-if="isReady" :settings="settings" :legend="t('web.labels.default.legend')" />
    <p v-else-if="!formats.failed.value" role="status">{{ t('web.settings.loading') }}</p>
    <LabelFormatsSection :route-name="LabelsRoute.SETTINGS" :can-write="canWrite" @changed="formats.refresh()" />
  </div>
</template>

<style scoped>
.label-settings {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-6);
}
</style>
