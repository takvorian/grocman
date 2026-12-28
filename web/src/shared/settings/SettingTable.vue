<script setup lang="ts">
import { computed } from 'vue';
import type { SettingEntry } from './useSettingEntries';
import type { EditorValue } from './settingValues';
import { useSettingDisplay } from './settingDisplay';
import SettingTableRow from './SettingTableRow.vue';

/**
 * FM-SET, W23.2: settings that are sets of the same enum as one table of check boxes: a row for each setting, a column
 * for each value ("which events are told in which way").
 */
const props = defineProps<{ entries: readonly SettingEntry[]; label: string; head: string }>();
const emit = defineEmits<{ input: [key: string, value: EditorValue]; reset: [key: string] }>();
const display = useSettingDisplay();
/** Every value a row allows; the rows are settings of the same enum, but need not allow the same of its values. */
const columns = computed(() => {
  const options = props.entries.flatMap((entry) => display.options(entry.setting, entry.input));
  return options.filter(({ value }, index) => options.findIndex((other) => other.value === value) === index);
});
</script>

<template>
  <div class="setting-table">
    <table>
      <caption class="visually-hidden">{{ label }}</caption>
      <thead>
        <tr>
          <th scope="col">{{ head }}</th>
          <th v-for="column in columns" :key="column.value" scope="col" class="setting-table__value">
            {{ column.label }}
          </th>
        </tr>
      </thead>
      <tbody>
        <SettingTableRow v-for="entry in entries" :key="entry.setting.key" :entry="entry" :columns="columns"
          @input="emit('input', entry.setting.key, $event)" @reset="emit('reset', entry.setting.key)" />
      </tbody>
    </table>
  </div>
</template>

<style scoped>
.setting-table {
  overflow-x: auto;
}

.setting-table table {
  width: 100%;
  border-collapse: collapse;
}

.setting-table th {
  padding: var(--app-space-2);
  color: var(--app-text-muted);
  font-size: 0.8125rem;
  text-align: start;
  border-bottom: 1px solid var(--app-border-strong);
}

.setting-table .setting-table__value {
  width: 4rem;
  text-align: center;
}
</style>
