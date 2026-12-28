<script setup lang="ts">
import { computed, onMounted } from 'vue';
import { usePreferencesStore } from '@/app/stores/preferences';
import { useSessionStore } from '@/app/stores/session';
import { enumKey, textKey, useText } from '@/shared/i18n';
import { ReferenceFailure, useCombinedFailure, useReferenceList, type ReferenceList } from '@/shared/record';
import {
  recordOptions, settingFieldId, SettingEntriesForm, useSettingEntries, type NamedRecord, type SettingGroup,
} from '@/shared/settings';
import { UiPageHeader, type ChoiceOption } from '@/shared/ui';
import { loadAllUnits } from '@/shared/units';
import { SETTING_TEXTS } from './settingTexts';
import { loadLocations } from './stockApi';

/**
 * W23.1 "Bestand & Haltbarkeit", FM-SET: how many days ahead stock counts as expiring or to chill (FM-S-3, FM-CH-2), and the
 * unit and the location of new products (FM-P-1). Units and locations are read with MASTERDATA_READ: without it they are
 * named by their numbers.
 */
const GROUP = 'stock.';
const UNIT = 'stock.defaultUnitId';
const LOCATION = 'stock.defaultLocationId';
const { t } = useText();
const session = useSessionStore();
const preferences = usePreferencesStore();
const mayReadRecords = computed(() => session.holdsAny(['MASTERDATA_READ']));

function records(load: (signal: AbortSignal) => Promise<NamedRecord[]>): ReferenceList<NamedRecord> {
  return useReferenceList<NamedRecord>((signal) => (mayReadRecords.value ? load(signal) : Promise.resolve([])));
}
const units = records(loadAllUnits);
const locations = records(loadLocations);
const { failure, failedLabels } = useCombinedFailure([
  { label: textKey('web.stockSettings.units'), list: units },
  { label: textKey('web.stockSettings.locations'), list: locations },
]);

/** D36 (a): a record that is inactive or deleted counts as none; the choice says so. */
function optionsOf(list: ReferenceList<NamedRecord>): (named: readonly string[]) => ChoiceOption[] {
  return (named) => {
    const isRead = mayReadRecords.value && list.records.value !== undefined;
    return recordOptions(list.records.value ?? [], named, {
      none: t('web.stockSettings.none'),
      inactive: (name) => t('web.stockSettings.inactive', [name]),
      missing: (id) => (isRead ? t('web.stockSettings.deleted', [id]) : t('web.stockSettings.unknown', [id])),
    });
  };
}

const settings = useSettingEntries({
  include: ({ key }) => key.startsWith(GROUP),
  texts: SETTING_TEXTS,
  choices: { [UNIT]: optionsOf(units), [LOCATION]: optionsOf(locations) },
  applied: (answer) => preferences.applySettings(answer),
});
onMounted(() => settings.load());

const isReady = computed(() => !settings.loading.value
  && [units, locations].every((list) => list.records.value !== undefined || list.failed.value));
const groups = computed<SettingGroup[]>(() => [
  { id: 'leadDays', legend: t('web.stockSettings.leadDays'),
    keys: ['stock.bestBeforeLeadDays', 'stock.useByLeadDays', 'stock.chillLeadDays'] },
  { id: 'newProducts', legend: t('web.stockSettings.newProducts'), keys: [UNIT, LOCATION] },
]);
</script>

<template>
  <UiPageHeader :title="t('web.settings.tab.stock')" />
  <SettingEntriesForm v-if="isReady" :settings="settings" :legend="t('web.settings.tab.stock')" :groups="groups">
    <template #after-newProducts>
      <ReferenceFailure :list="failure" :text="t('web.stockSettings.failed', [failedLabels])"
        :next-field="settingFieldId(UNIT)" />
      <p v-if="!mayReadRecords" class="stock-settings__note">
        {{ t('web.stockSettings.notReadable', [t(enumKey('Permission', 'MASTERDATA_READ'))]) }}
      </p>
    </template>
  </SettingEntriesForm>
  <p v-else role="status">{{ t('web.settings.loading') }}</p>
</template>

<style scoped>
.stock-settings__note {
  margin: 0;
}
</style>
