<script setup lang="ts">
import { ref, useTemplateRef } from 'vue';
import { useForm } from '@/shared/form';
import { useText } from '@/shared/i18n';
import {
  ListAndPanel, RecordCreateDialog, RecordLink, RecordMessage, RecordOrderList, ReferenceFailure, useChosenRecord,
  useRecordSection, useReferenceList, type RecordPanelHandle,
} from '@/shared/record';
import { UiButton, UiTextField } from '@/shared/ui';
import { things, type Place, type Thing, type ThingForm } from './recordDemo';
import ThingPanel from './ThingPanel.vue';

/**
 * Test support only: two lists of the same things, each with its parameter (`?first=1`, `?second=2`), the order of the
 * things, the order of a store with places of its own (W10.3), a reference list and a create dialog.
 */
const IDS = [1, 2, 3, 999];
const NEXT_FIELD = 'next';
const firstName = (id: number) => `first ${id}`;
const secondName = (id: number) => `second ${id}`;
const { t } = useText();
const first = useChosenRecord('recordDemo', 'first', useTemplateRef<RecordPanelHandle<Thing>>('firstPanel'));
const second = useChosenRecord('recordDemo', 'second', useTemplateRef<RecordPanelHandle<Thing>>('secondPanel'),
  { yieldsTo: ['first'] });
const section = useRecordSection<Thing>({ chosen: first, reload: () => Promise.resolve() });
const { creating, revision, changes, refresh } = section;
const reference = useReferenceList(() => things.loadAll());
const empty: ThingForm = { name: '' };
const form = useForm<ThingForm, Thing>({ id: 'new', initial: empty, rules: {}, save: (values) => things.create(values) });

/** The store whose order is shown instead of that of the things. */
const store = ref<string>();
function showOtherStore(): void {
  store.value = store.value === 'A' ? 'B' : 'A';
}
const loadPlaces = (of: string) => () => things.loadPlaces(of);
const savePlaces = (of: string) => (order: readonly Place[]) => things.reorderPlaces(of, order);
/** Another change of the same places: it shares `busy` and the message with their order. */
const resetOrder = (of: string) => changes.run(async () => {
  await things.resetPlaces(of);
  await refresh();
});
</script>

<template>
  <ListAndPanel equal>
    <template #list>
      <nav>
        <RecordLink v-for="id in IDS" :key="id" :chosen="first" :record-id="id">{{ firstName(id) }}</RecordLink>
      </nav>
      <nav>
        <RecordLink v-for="id in IDS" :key="id" :chosen="second" :record-id="id">{{ secondName(id) }}</RecordLink>
      </nav>
      <UiButton :label="t('web.demo.new')" @click="creating = true" />
      <UiButton :label="t('web.demo.updatedAt')" @click="refresh()" />
      <UiButton :label="t('web.demo.delete')" @click="first.dropDeleted(first.id.value ?? 0)" />
      <UiButton :label="t('web.demo.otherStore')" @click="showOtherStore" />
      <RecordMessage :changes="changes" />
      <RecordOrderList v-if="store === undefined" :label="t('web.demo.title')" :load="() => things.loadAll()"
        :save="(order: readonly Thing[]) => things.reorder(order)" :revision="revision" :changes="changes"
        :saved="section.orderSaved" />
      <template v-else>
        <UiButton :label="t('web.demo.resetOrder')" :disabled="changes.busy.value" @click="resetOrder(store)" />
        <RecordOrderList :key="store" :label="t('web.demo.storeOrder')" :load="loadPlaces(store)" :save="savePlaces(store)"
          :revision="revision" :changes="changes">
          <template #item="{ record }">
            <RecordLink :chosen="first" :record-id="record.id">{{ record.name }}</RecordLink>
            <span>{{ record.version }}</span>
          </template>
        </RecordOrderList>
      </template>
      <ReferenceFailure :list="reference" :text="t('web.demo.categories')" :next-field="NEXT_FIELD" />
      <input :id="NEXT_FIELD" type="text">
    </template>
    <template #panel>
      <ThingPanel v-if="first.param.value !== undefined" :key="first.param.value" ref="firstPanel"
        :id-param="first.param.value" :can-write="true" :revision="revision" :changes="changes"
        :chosen-here="first.chosenHere.value"
        @changed="refresh()" />
      <ThingPanel v-if="second.param.value !== undefined" :key="second.param.value" ref="secondPanel"
        :id-param="second.param.value" :can-write="false" :revision="revision" :changes="changes"
        :chosen-here="second.chosenHere.value" />
    </template>
  </ListAndPanel>
  <RecordCreateDialog :open="creating" :title="t('web.demo.new')" :form="form" :initial="empty"
    @close="creating = false" @created="section.created">
    <UiTextField v-bind="form.bind('name')" :label="t('web.demo.name')" />
  </RecordCreateDialog>
</template>
