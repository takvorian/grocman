<script setup lang="ts">
import { computed, onMounted, ref, useTemplateRef, watch } from 'vue';
import { textKey, useText } from '@/shared/i18n';
import {
  ListAndPanel, PageNote, RecordMessage, RecordSection, ReferenceFailure, useChosenRecord, useRecordActions,
  useRecordSection, useReferenceList, type OrderListHandle, type RecordPanelHandle,
} from '@/shared/record';
import { UiButton, UiSelectField } from '@/shared/ui';
import { PRODUCT_GROUPS_HASH } from './addresses';
import GroupCreateDialog from './GroupCreateDialog.vue';
import { groupBody, groupValues } from './groupForm';
import GroupOrderList from './GroupOrderList.vue';
import GroupPanel from './GroupPanel.vue';
import {
  deleteProductGroup, loadAllStores, loadProductGroup, updateProductGroup, type ProductGroup,
} from './storesApi';

/**
 * W10.2, W10.3: the product groups, always shown in an order (sketch W10): the default one or that of a chosen store,
 * with the chosen group beside them, in view while the list scrolls: there may be many groups, and no pages.
 */
const props = defineProps<{ canWrite: boolean; /** Counts the changes of the stores above. */
  storesRevision: number; }>();
const emit = defineEmits<{
  storeGone: [];
  /** The groups are on the page (once). */
  shown: [];
}>();
const { t } = useText();
const SOURCE_ID = 'product-group-order-source';
/** The value of the select for the default order. */
const DEFAULT_ORDER = '';

const chosen = useChosenRecord('stores', 'group', useTemplateRef<RecordPanelHandle<ProductGroup>>('panel'),
  { yieldsTo: ['store'], hash: PRODUCT_GROUPS_HASH });
const order = useTemplateRef<OrderListHandle>('order');
const section = useRecordSection<ProductGroup>({ chosen, reload: async () => order.value?.settled() });
const { creating, revision } = section;
const part = useTemplateRef<InstanceType<typeof RecordSection>>('part');
defineExpose({ heading: computed(() => part.value?.heading ?? null) });
onMounted(async () => {
  await order.value?.settled();
  emit('shown');
});

const actions = useRecordActions<ProductGroup>({
  chosen,
  section,
  isUsed: ({ usage }) => usage.total > 0,
  remove: deleteProductGroup,
  activation: {
    inUseCode: 'PRODUCT_GROUP_IN_USE',
    load: loadProductGroup,
    save: (group, active) => updateProductGroup(group.id,
      { ...groupBody(groupValues(group)), active, version: group.version }),
  },
});

const stores = useReferenceList(loadAllStores);
watch(() => props.storesRevision, () => stores.refresh());

const source = ref(DEFAULT_ORDER);
const sourceStore = computed(() => stores.records.value?.find(({ id }) => String(id) === source.value));
/** The store was deleted: the default order is shown in its place. */
watch(stores.records, () => {
  if (sourceStore.value === undefined) {
    source.value = DEFAULT_ORDER;
  }
});
const sources = computed(() => (stores.records.value ?? []).map(({ id, name, active }) => ({ value: String(id),
  label: active ? name : t('web.stores.order.inactiveStore', [name]) })));

/** Found out only here that someone else deleted the store: says so and has the stores read again. */
function storeGone(): void {
  const name = sourceStore.value?.name ?? '';
  source.value = DEFAULT_ORDER;
  section.changes.show({ key: textKey('web.stores.order.storeGone'), args: [name] });
  emit('storeGone');
}
</script>

<template>
  <RecordSection ref="part" :title="t('web.stores.group.title')">
    <template v-if="canWrite" #actions>
      <UiButton icon="add" :label="t('web.stores.group.new')" @click="creating = true" />
    </template>
    <ListAndPanel>
      <template #list>
        <UiSelectField :id="SOURCE_ID" v-model="source" :label="t('web.stores.order.source')" :options="sources"
          :placeholder="t('web.stores.order.default')" />
        <ReferenceFailure :list="stores" :text="t('web.stores.order.storesFailed')" :next-field="SOURCE_ID" />
        <RecordMessage :changes="section.changes" :actions="actions" />
        <GroupOrderList :key="source" ref="order" :store="sourceStore" :can-write="canWrite" :chosen="chosen"
          :section="section" :actions="actions" @store-gone="storeGone" />
      </template>
      <template #panel>
        <GroupPanel v-if="chosen.param.value !== undefined" :key="chosen.param.value" ref="panel"
          :id-param="chosen.param.value" :can-write="canWrite" :revision="revision" :changes="section.changes"
          :chosen-here="chosen.chosenHere.value" @changed="section.refresh()" />
        <PageNote v-else placeholder>{{ canWrite ? t('web.stores.group.choose')
          : t('web.stores.group.chooseToView') }}</PageNote>
        <PageNote>{{ t('web.stores.order.explanation') }}</PageNote>
      </template>
    </ListAndPanel>
    <GroupCreateDialog v-if="canWrite" :open="creating" @close="creating = false" @created="section.created" />
  </RecordSection>
</template>
