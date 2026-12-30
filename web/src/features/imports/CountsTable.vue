<script setup lang="ts">
import { computed, useId } from 'vue';
import type { ImportCountsResponse } from '@/api';
import { useFormat } from '@/shared/format';
import { enumKey, textKey, useText, type TextKey } from '@/shared/i18n';

/**
 * W26.3, W26.4: what happens (`planned`) or happened to the records of each kind, a few rows the server names, in its
 * order. The heads say what the numbers count. Where it does not fit it scrolls in itself, the first column stays.
 */
const props = defineProps<{ counts: readonly ImportCountsResponse[]; caption: string; planned?: boolean }>();
type Counter = Exclude<keyof ImportCountsResponse, 'entity'>;
const { t } = useText();
const format = useFormat();
const captionId = useId();

const columns = computed<{ counter: Counter; head: TextKey }[]>(() => [
  { counter: 'read', head: textKey('web.import.count.read') },
  { counter: 'created', head: props.planned ? textKey('web.import.count.toCreate') : textKey('web.import.count.created') },
  { counter: 'updated', head: props.planned ? textKey('web.import.count.toUpdate') : textKey('web.import.count.updated') },
  { counter: 'unchanged', head: textKey('web.import.count.unchanged') },
  { counter: 'skipped', head: textKey('web.import.count.skipped') },
  { counter: 'failed', head: textKey('web.import.count.failed') },
]);
</script>

<template>
  <div class="counts-table" role="region" :aria-labelledby="captionId" tabindex="0">
    <table>
      <caption :id="captionId" class="visually-hidden">{{ caption }}</caption>
      <thead>
        <tr>
          <th scope="col">{{ t('web.import.count.entity') }}</th>
          <th v-for="column in columns" :key="column.counter" scope="col" class="counts-table__number">
            {{ t(column.head) }}
          </th>
        </tr>
      </thead>
      <tbody>
        <tr v-for="row in counts" :key="row.entity">
          <th scope="row">{{ t(enumKey('ImportEntity', row.entity)) }}</th>
          <td v-for="column in columns" :key="column.counter" class="counts-table__number">
            {{ format.number(row[column.counter]) }}
          </td>
        </tr>
      </tbody>
    </table>
  </div>
</template>

<style scoped>
.counts-table {
  position: relative; /* holds the hidden caption, which would widen the page otherwise */
  max-width: 56rem;
  overflow-x: auto;
  background: var(--app-surface);
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
}

.counts-table:focus-visible {
  outline: 2px solid var(--app-focus);
}

.counts-table table {
  width: 100%;
  border-collapse: collapse;
}

.counts-table th,
.counts-table td {
  padding: var(--app-space-2) var(--app-space-3);
  text-align: start;
  vertical-align: bottom;
}

.counts-table thead th {
  min-width: 5rem;
  color: var(--app-text-muted);
  font-size: 0.8125rem;
}

.counts-table tbody tr {
  border-top: 1px solid var(--app-border);
}

.counts-table th:first-child {
  position: sticky;
  left: 0;
  background: var(--app-surface);
}

.counts-table .counts-table__number {
  text-align: end;
  font-variant-numeric: tabular-nums;
}
</style>
