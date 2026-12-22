<script setup lang="ts">
import { ref, useTemplateRef } from 'vue';
import { useForm } from '@/shared/form';
import { useText } from '@/shared/i18n';
import {
  ListAndPanel, RecordCreateDialog, RecordLink, RecordOrderList, ReferenceFailure, useChosenRecord, useReferenceList,
  type RecordPanelHandle,
} from '@/shared/record';
import { UiButton, UiTextField } from '@/shared/ui';
import { things, type Thing, type ThingForm } from './recordDemo';
import ThingPanel from './ThingPanel.vue';

/**
 * Test support only: two lists of the same things, each with its parameter (`?first=1`, `?second=2`), the order of the
 * things, a reference list and a create dialog.
 */
const IDS = [1, 2, 3, 999];
const NEXT_FIELD = 'next';
const firstName = (id: number) => `first ${id}`;
const secondName = (id: number) => `second ${id}`;
const { t } = useText();
const revision = ref(0);
const creating = ref(false);
const first = useChosenRecord('recordDemo', 'first', useTemplateRef<RecordPanelHandle<Thing>>('firstPanel'));
const second = useChosenRecord('recordDemo', 'second', useTemplateRef<RecordPanelHandle<Thing>>('secondPanel'));
const reference = useReferenceList(() => things.loadAll());
const empty: ThingForm = { name: '' };
const form = useForm<ThingForm, Thing>({ id: 'new', initial: empty, rules: {}, save: (values) => things.create(values) });
</script>

<template>
  <ListAndPanel>
    <template #list>
      <nav>
        <RecordLink v-for="id in IDS" :key="id" :chosen="first" :record-id="id">{{ firstName(id) }}</RecordLink>
      </nav>
      <nav>
        <RecordLink v-for="id in IDS" :key="id" :chosen="second" :record-id="id">{{ secondName(id) }}</RecordLink>
      </nav>
      <UiButton :label="t('web.demo.new')" @click="creating = true" />
      <UiButton :label="t('web.demo.updatedAt')" @click="revision += 1" />
      <UiButton :label="t('web.demo.delete')" @click="first.dropDeleted(first.id.value ?? 0)" />
      <RecordOrderList :label="t('web.demo.title')" :load="() => things.loadAll()"
        :save="(order) => things.reorder(order)" :revision="revision" @saved="first.takeOwnChanges" />
      <ReferenceFailure :list="reference" :text="t('web.demo.categories')" :next-field="NEXT_FIELD" />
      <input :id="NEXT_FIELD" type="text">
    </template>
    <template #panel>
      <ThingPanel v-if="first.param.value !== undefined" :key="first.param.value" ref="firstPanel"
        :id-param="first.param.value" :can-write="true" :revision="revision" :chosen-here="first.chosenHere.value"
        @changed="revision += 1" />
      <ThingPanel v-if="second.param.value !== undefined" :key="second.param.value" ref="secondPanel"
        :id-param="second.param.value" :can-write="false" :revision="revision" :chosen-here="second.chosenHere.value" />
    </template>
  </ListAndPanel>
  <RecordCreateDialog :open="creating" :title="t('web.demo.new')" :form="form" :initial="empty"
    @close="creating = false" @created="(thing, save) => { creating = false; void first.showCreated(thing.id, save); }">
    <UiTextField v-bind="form.bind('name')" :label="t('web.demo.name')" />
  </RecordCreateDialog>
</template>
