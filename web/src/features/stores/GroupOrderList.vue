<script setup lang="ts">
import { onScopeDispose, ref, useTemplateRef } from 'vue';
import { ErrorCode, isApiError } from '@/api';
import { confirm } from '@/shared/composables/confirmation';
import { useFormat } from '@/shared/format';
import { textKey, useText } from '@/shared/i18n';
import {
  RecordLink, RecordOrderList, type ChosenRecord, type OrderListHandle, type RecordActions, type RecordSectionState,
} from '@/shared/record';
import { UiBadge, UiButton, UiIcon, UiMenuButton } from '@/shared/ui';
import {
  loadGroupOrder, resetGroupOrder, saveGroupOrder, type GroupOrder, type GroupPlace, type ProductGroup,
} from './storesApi';

/**
 * W10.3, FM-L-3: all product groups in the default order, or in the order that applies to a store. Moving one gives the
 * store an order of its own; "back to the default order" deletes it. One instance per source (`:key`), so that no late
 * answer about another store ends up here.
 */
const props = defineProps<{
  /** The store whose order is shown; without it the default order. */
  store?: { id: number; name: string };
  canWrite: boolean;
  chosen: ChosenRecord<ProductGroup>;
  section: RecordSectionState<ProductGroup>;
  actions: RecordActions<ProductGroup>;
}>();
/** Someone else deleted the store. */
const emit = defineEmits<{ storeGone: [] }>();
const { t } = useText();
const format = useFormat();
const { changes, revision, refresh } = props.section;
const list = useTemplateRef<OrderListHandle>('list');
defineExpose<OrderListHandle>({ settled: async () => list.value?.settled() });

/** Whether the store has an order of its own; `undefined` until it is read. */
const own = ref<boolean>();
/** Readings may overlap; the latest one counts, as in the list. */
let readings = 0;

async function load(signal: AbortSignal): Promise<GroupPlace[] | undefined> {
  readings += 1;
  const reading = readings;
  try {
    const order = await loadGroupOrder(props.store?.id, signal);
    return reading === readings ? take(order) : order.places;
  } catch (error) {
    if (props.store !== undefined && isApiError(error, ErrorCode.NOT_FOUND)) {
      emit('storeGone');
      return undefined;
    }
    throw error;
  }
}

function take(order: GroupOrder): GroupPlace[] {
  own.value = order.own;
  return order.places;
}

const save = async (reordered: readonly GroupPlace[]) => take(await saveGroupOrder(props.store?.id, reordered));

const groupsOf = (places: readonly GroupPlace[]) => places.map(({ group }) => group);

/** The user chose another source meanwhile: this list is gone. */
let gone = false;
onScopeDispose(() => {
  gone = true;
});

/**
 * Only the default order changes the groups themselves; the places in the order of a store have their own versions.
 * The list shown instead of this one may have read the order before it was saved, and an order that follows the default
 * one shows it: it reads again. Nothing waits for that here, as the change is still running.
 */
function saved(before: readonly GroupPlace[], after: readonly GroupPlace[]): void {
  if (props.store === undefined) {
    props.section.orderSaved(groupsOf(before), groupsOf(after));
  }
  if (gone) {
    void refresh();
  }
}

/** The question included: the button keeps the focus, which returns to it from there (Q-UX-1). */
const resetting = ref(false);
async function reset({ id, name }: { id: number; name: string }): Promise<void> {
  if (changes.busy.value) {
    return;
  }
  resetting.value = true;
  await changes.run(async () => {
    if (await confirm({ title: textKey('web.stores.order.resetTitle'),
      message: textKey('web.stores.order.resetMessage'), args: [name], confirm: textKey('web.stores.order.reset'),
      cancel: textKey('web.confirm.cancel'), destructive: true })) {
      await resetGroupOrder(id);
      await refresh();
    }
  }).finally(() => {
    resetting.value = false;
  });
}
</script>

<template>
  <div v-if="store !== undefined" class="group-order__source" tabindex="-1" data-focus-home>
    <span role="status">
      {{ own === undefined ? '' : own ? t('web.stores.order.own')
        : canWrite ? t('web.stores.order.followsDefault') : t('web.stores.order.followsDefaultToView') }}
    </span>
    <UiButton v-if="canWrite && own === true" variant="secondary" icon="undo" :label="t('web.stores.order.reset')"
      :busy="resetting" :disabled="changes.busy.value" @click="reset(store)" />
  </div>
  <RecordOrderList ref="list" :label="store === undefined ? t('web.stores.order.defaultTitle')
    : t('web.stores.order.storeTitle', [store.name])" :load="load" :save="save" :saved="saved" :changes="changes"
    :revision="revision" :editable="canWrite">
    <template #item="{ record: { group, version }, index, busy }">
      <span class="group-order__position">{{ format.number(index + 1) }}</span>
      <span class="group-order__names">
        <span class="group-order__name">
          <RecordLink :chosen="chosen" :record-id="group.id">{{ group.name }}</RecordLink>
          <UiBadge v-if="!group.active" tone="muted">{{ t('web.stores.inactive') }}</UiBadge>
          <UiBadge v-if="own === true && version === undefined">
            {{ t('web.stores.order.unplaced') }}
          </UiBadge>
        </span>
        <span v-if="group.description !== undefined" class="group-order__description">{{ group.description }}</span>
      </span>
      <span class="group-order__uses">{{ t('web.stores.group.uses', [format.number(group.usage.products)]) }}</span>
      <UiMenuButton v-if="canWrite" :id="`product-group-actions-${group.id}`"
        :label="t('web.list.rowActions', [group.name])" :entries="actions.entries(group)" :disabled="busy">
        <UiIcon name="more" />
      </UiMenuButton>
    </template>
  </RecordOrderList>
</template>

<style scoped>
.group-order__source {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-2) var(--app-space-3);
  align-items: center;
}

.group-order__position {
  min-width: 1.5rem;
  color: var(--app-text-muted);
  font-variant-numeric: tabular-nums;
  text-align: right;
}

.group-order__names {
  display: flex;
  flex: 1 1 8rem;
  flex-direction: column;
  min-width: 0;
}

.group-order__name {
  display: flex;
  flex-wrap: wrap;
  gap: 0 var(--app-space-2);
  align-items: center;
}

.group-order__description,
.group-order__uses {
  color: var(--app-text-muted);
  font-size: 0.875rem;
}

.group-order__uses {
  white-space: nowrap;
}
</style>
