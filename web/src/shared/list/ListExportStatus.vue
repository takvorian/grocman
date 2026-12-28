<script setup lang="ts" generic="Row, F extends FilterDefinitions">
import { TRY_AGAIN, useStoredMessages } from '@/shared/form/storedMessages';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { UiButton, UiMessage } from '@/shared/ui';
import type { FilterDefinitions } from './filters';
import { EXPORT_ROW_LIMIT, type ListView } from './useListView';

/** W00.6: progress of a running CSV export with "cancel", or why the last one did not finish. */
defineProps<{ list: ListView<Row, F> }>();
const { t } = useText();
const format = useFormat();
const messages = useStoredMessages();
</script>

<template>
  <div role="status" class="list-export">
    <div v-if="list.exporting.status === 'running'" class="list-export__running">
      <span v-if="list.options.exportFile !== undefined">{{ t('web.list.exportPreparing') }}</span>
      <progress v-else :max="Math.max(list.exporting.total, 1)" :value="list.exporting.fetched"
        :aria-label="t('web.list.export')"></progress>
      <span v-if="list.options.exportFile === undefined">{{ t('web.list.exporting', [format.number(list.exporting.fetched), format.number(list.exporting.total)]) }}</span>
      <UiButton variant="secondary" :label="t('web.list.cancelExport')" @click="list.cancelExport()" />
    </div>
    <UiMessage v-else-if="list.exporting.status === 'tooMany'" tone="info" :dismiss-label="t('web.list.dismiss')"
      @dismiss="list.cancelExport()">
      {{ t('web.list.exportTooMany', [format.number(list.exporting.total), format.number(EXPORT_ROW_LIMIT)]) }}
    </UiMessage>
    <UiMessage v-else-if="list.exporting.status === 'incomplete'" tone="info" :dismiss-label="t('web.list.dismiss')"
      @dismiss="list.cancelExport()">
      {{ t('web.list.exportIncomplete', [format.number(list.exporting.fetched), format.number(list.exporting.total)]) }}
    </UiMessage>
    <UiMessage v-else-if="list.exporting.status === 'refused' && list.exporting.refusal !== undefined" tone="info"
      :dismiss-label="t('web.list.dismiss')" @dismiss="list.cancelExport()">
      {{ messages.text(list.exporting.refusal, TRY_AGAIN) }}
    </UiMessage>
    <UiMessage v-else-if="list.exporting.status === 'failed'" :dismiss-label="t('web.list.dismiss')"
      @dismiss="list.cancelExport()">
      {{ t('web.list.exportFailed') }}
    </UiMessage>
  </div>
</template>

<style scoped>
.list-export:empty {
  display: none;
}

.list-export {
  margin-top: var(--app-space-3);
}

.list-export__running {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--app-space-3);
}

.list-export__running progress {
  width: 12rem;
  accent-color: var(--app-selected);
}
</style>
