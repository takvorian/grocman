<script setup lang="ts">
import { computed, ref, shallowRef, useId, useTemplateRef } from 'vue';
import type { LeaveRequests } from '@/shared/form';
import { textKey, useText } from '@/shared/i18n';
import {
  booleanFilter, containsText, DataTable, listColumns, listHeaders, pageLocally, useListView,
} from '@/shared/list';
import {
  ListAndPanel, PageNote, RecordLink, RecordMessage, RecordSection, useChosenRecord, useRecordActions, useRecordSection,
  type RecordPanelHandle,
} from '@/shared/record';
import { UiButton, type MenuEntry } from '@/shared/ui';
import FileTabStatus from './FileTabStatus.vue';
import { useFileTab } from './fileTab';
import LabelFormatCreateDialog from './LabelFormatCreateDialog.vue';
import { formatBody, formatValues } from './labelFormatForm';
import LabelFormatPanel from './LabelFormatPanel.vue';
import { deleteFormat, loadAllFormats, loadFormat, loadTestPage, updateFormat, type LabelFormat } from './labelsApi';
import { useFormatText } from './useFormatText';

/**
 * W27.5, FM-QR-5: the label formats with the chosen one beside them; the same on the page of the labels and among the
 * settings. The chosen format is in the address (`?format=3`).
 */
const props = defineProps<{ routeName: string; canWrite: boolean }>();
const emit = defineEmits<{ changed: [] }>();
const { t, locale } = useText();
const words = useFormatText();
const chosen = useChosenRecord(props.routeName, 'format', useTemplateRef<RecordPanelHandle<LabelFormat>>('panel'));
const section = useRecordSection<LabelFormat>({ chosen, reload: (options): Promise<void> => formats.reload(options) });
const { revision } = section;

/** The dialog of a new format; `template`: the one it starts from. */
const creating = shallowRef<{ template?: LabelFormat }>();
const opening = ref(0);

function create(template?: LabelFormat): void {
  opening.value += 1;
  creating.value = template === undefined ? {} : { template };
}

async function created(format: LabelFormat, save: LeaveRequests): Promise<void> {
  creating.value = undefined;
  await section.created(format, save);
  emit('changed');
}

const statusId = useId();
const testPage = useFileTab(statusId);
function test({ id }: LabelFormat): void {
  void testPage.open(t('web.labels.pdf.creating'), () => loadTestPage(id));
}

const columns = listColumns<LabelFormat>()([
  { key: 'name', label: textKey('web.labels.formats.name'), value: (format) => format.name, sortField: 'name',
    hideable: false, width: { min: 8, max: 16 } },
  { key: 'sheet', label: textKey('web.labels.format.sheet'), value: words.sheet, singleLine: true },
  { key: 'perSheet', label: textKey('web.labels.formats.perSheet'), type: 'number',
    value: ({ columns: across, rows }) => across * rows },
  { key: 'label', label: textKey('web.labels.format.label'), value: words.label, singleLine: true },
  { key: 'code', label: textKey('web.labels.format.code'), value: words.code, singleLine: true, hiddenByDefault: true },
  { key: 'system', label: textKey('web.labels.formats.shipped'), type: 'boolean', value: (format) => format.system,
    hiddenByDefault: true },
  { key: 'active', label: textKey('web.labels.formats.active'), type: 'boolean', value: (format) => format.active,
    sortField: 'active' },
]);

const actions = useRecordActions<LabelFormat>({
  chosen,
  // the choices of the default format follow, too
  section: { changes: section.changes, refresh: async () => {
    emit('changed');
    await section.refresh();
  } },
  isUsed: () => false, // nothing refers to a format: each one can be deleted (D42 e)
  remove: deleteFormat,
  activation: {
    inUseCode: '', // therefore no deletion is refused as "in use"
    load: loadFormat,
    save: (format, active) => updateFormat(format.id, { ...formatBody(formatValues(format)), active,
      version: format.version }),
  },
});

function rowActions(format: LabelFormat): MenuEntry[] {
  const testing: MenuEntry = { kind: 'action', id: 'test', label: t('web.labels.testPrint'), select: () => test(format) };
  return props.canWrite ? [
    { kind: 'action', id: 'copy', label: t('web.labels.formats.copy'), icon: 'add', select: () => create(format) },
    testing, { kind: 'separator', id: 'before-changes' }, ...actions.entries(format),
  ] : [testing];
}

const formats = useListView({
  viewKey: 'labels.formats',
  title: textKey('web.labels.formats.title'),
  search: textKey('web.labels.formats.search'),
  columns,
  rowKey: (format) => format.id,
  compact: true,
  isSelected: (format) => format.id === chosen.id.value,
  rowActions,
  rowActionsDisabled: () => section.changes.busy.value,
  filters: {
    active: booleanFilter(textKey('web.labels.formats.active'),
      { yes: textKey('web.list.activeOnly'), no: textKey('web.list.inactiveOnly') }),
  },
  // the endpoint has no name search, so the few formats of a household are searched here
  load: async (query, signal) => pageLocally(await loadAllFormats(signal, listHeaders(query)), query, {
    columns,
    matches: (format, search) => containsText(format.name, search),
    passes: (format, filters) => filters.active === null || format.active === filters.active,
  }, locale.value),
});

function panelChanged(): void {
  emit('changed');
  void section.refresh();
}
const choose = computed(() => (props.canWrite ? t('web.labels.formats.choose') : t('web.labels.formats.chooseToView')));
</script>

<template>
  <RecordSection :title="t('web.labels.formats.title')">
    <template v-if="canWrite" #actions>
      <UiButton icon="add" :label="t('web.labels.formats.new')" @click="create()" />
    </template>
    <FileTabStatus :id="statusId" :tab="testPage" />
    <ListAndPanel>
      <template #list>
        <RecordMessage :changes="section.changes" />
        <DataTable :list="formats">
          <template #cell-name="{ row, text }">
            <RecordLink :chosen="chosen" :record-id="row.id">{{ text }}</RecordLink>
          </template>
        </DataTable>
        <PageNote v-if="canWrite">{{ t('web.labels.formats.deleteHint') }}</PageNote>
      </template>
      <template #panel>
        <LabelFormatPanel v-if="chosen.param.value !== undefined" :key="chosen.param.value" ref="panel"
          :id-param="chosen.param.value" :can-write="canWrite" :revision="revision" :changes="section.changes"
          :chosen-here="chosen.chosenHere.value" :testing="testPage.busy.value" @changed="panelChanged" @test="test" />
        <PageNote v-else placeholder>{{ choose }}</PageNote>
        <PageNote>{{ t('web.labels.formats.explanation') }}</PageNote>
      </template>
    </ListAndPanel>
    <LabelFormatCreateDialog v-if="canWrite && creating !== undefined" :key="opening" :template="creating.template"
      @close="creating = undefined" @created="created" />
  </RecordSection>
</template>
