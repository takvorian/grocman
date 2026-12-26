<script setup lang="ts">
import { api, call, type Ref as RecordRef } from '@/api';
import { enumKey, textKey, useText } from '@/shared/i18n';
import {
  choiceFilter, DataTable, listColumns, listHeaders, pageParams, useListView, type ChoiceFilter,
} from '@/shared/list';
import type { ReferenceList } from '@/shared/record';
import { UiColorMarker, UiIcon, type ChoiceOption, type MenuEntry } from '@/shared/ui';
import { ACTION_ICON_NAMES } from './actionIcons';
import { FACTOR_FRACTION_DIGITS } from './limits';
import { TRANSITION_LABELS } from './transitionForm';
import type { Transition, TransitionLists } from './transitions';
import { useTransitionText } from './transitionText';

/** W09.2, W04.5: the state changes of all products, or of one (`productId`); the page around it changes them. */
const props = defineProps<{
  /** Where the list remembers its state: a constant per list. */
  viewKey: string;
  /** Fixed while the list is there. */
  productId?: number;
  lists: TransitionLists;
  /** The one shown beside the list. */
  selectedId?: number | undefined;
  canWrite: boolean;
  /** Blocks the menus while a change runs. */
  busy: boolean;
  actions: (transition: Transition) => MenuEntry[];
}>();
defineSlots<{
  /** The name of the product, for a link to the state change. */
  product?: (scope: { transition: Transition; text: string }) => unknown;
}>();
const { t } = useText();
const text = useTransitionText();
const ofOneProduct = props.productId !== undefined;

/** In rem: long names wrap (Q-UX-1). */
const NAME_WIDTH = { min: 5, max: 14 };
const STATE_WIDTH = { min: 4, max: 10 };
const { lists } = props;

const productColumn = listColumns<Transition>()([
  { key: 'product', label: TRANSITION_LABELS.productId, value: ({ product }) => text.current(lists.products, product),
    sortField: 'product', hideable: false, width: NAME_WIDTH },
]);
const columns = listColumns<Transition>()([
  ...(ofOneProduct ? [] : productColumn),
  { key: 'action', label: TRANSITION_LABELS.actionId, value: ({ action }) => text.current(lists.actions, action),
    sortField: 'action', hideable: false, width: NAME_WIDTH },
  { key: 'fromState', label: TRANSITION_LABELS.fromStateId, sortField: 'fromState', width: STATE_WIDTH,
    value: ({ fromState }) => (fromState === undefined ? t('web.states.transition.fresh')
      : text.current(lists.states, fromState)) },
  { key: 'toState', label: TRANSITION_LABELS.toStateId, value: ({ toState }) => text.current(lists.states, toState),
    sortField: 'toState', width: STATE_WIDTH },
  { key: 'due', label: TRANSITION_LABELS.dueMode, value: text.due, sortField: 'dueMode', width: NAME_WIDTH },
  // the bare number, for sorting and for calculating in the exported file
  { key: 'dueDays', label: TRANSITION_LABELS.dueDays, type: 'number', value: ({ dueDays }) => dueDays,
    sortField: 'dueDays', hiddenByDefault: true },
  { key: 'targetLocation', label: TRANSITION_LABELS.targetLocationId, sortField: 'targetLocation', width: NAME_WIDTH,
    value: ({ targetLocation }) => (targetLocation === undefined ? undefined
      : text.current(lists.locations, targetLocation)) },
  { key: 'yieldFactor', label: TRANSITION_LABELS.yieldFactor, type: 'number', value: ({ yieldFactor }) => yieldFactor,
    fractionDigits: FACTOR_FRACTION_DIGITS, sortField: 'yieldFactor' },
]);

function optionsOf(list: ReferenceList<RecordRef & { active: boolean }>): ChoiceOption[] {
  return (list.records.value ?? []).map((record) => ({ value: String(record.id), label: text.current(list, record) }));
}
const idIn = (value: string | undefined): number | undefined => (value ? Number(value) : undefined);
const filters: { product?: ChoiceFilter; action: ChoiceFilter; state: ChoiceFilter } = {
  ...(ofOneProduct ? {} : { product: choiceFilter(TRANSITION_LABELS.productId, () => optionsOf(lists.products)) }),
  action: choiceFilter(TRANSITION_LABELS.actionId, () => optionsOf(lists.actions)),
  state: choiceFilter(textKey('web.states.transition.state'), () => optionsOf(lists.states)),
};

const list = useListView({
  viewKey: props.viewKey,
  rememberFilters: !ofOneProduct, // or the next product would open with a part of its state changes
  title: textKey('web.states.transition.title'),
  search: ofOneProduct ? undefined : textKey('web.states.transition.search'),
  columns,
  rowKey: ({ id }) => id,
  rowName: ofOneProduct ? text.change : text.name,
  compact: true,
  defaultSort: ofOneProduct ? { field: 'action', direction: 'asc' } : { field: 'product', direction: 'asc' },
  isSelected: ({ id }) => id === props.selectedId,
  rowActions: (transition) => props.actions(transition),
  showRowActions: () => props.canWrite,
  rowActionsDisabled: () => props.busy,
  filters,
  load: (query, signal) => call(api.listProductTransitions({
    query: { ...pageParams(query), q: query.search || undefined,
      productId: props.productId ?? idIn(query.filters.product as string | undefined), actionId: idIn(query.filters.action),
      stateId: idIn(query.filters.state) },
    signal, headers: listHeaders(query),
  })),
});
defineExpose({ reload: (options?: { toFirstPage?: boolean }): Promise<void> => list.reload(options) });
</script>

<template>
  <DataTable :list="list">
    <template #cell-product="{ row, text: product }">
      <slot name="product" :transition="row" :text="product">{{ product }}</slot>
    </template>
    <template #cell-action="{ row, text: action }">
      <span class="transition-action">
        <span class="transition-action__icon" role="img" :title="t(enumKey('ActionIcon', row.action.icon))"
          :aria-label="t(enumKey('ActionIcon', row.action.icon))">
          <UiIcon :name="ACTION_ICON_NAMES[row.action.icon]" />
        </span>
        <span>{{ action }}</span>
      </span>
    </template>
    <template #cell-fromState="{ row, text: state }">
      <UiColorMarker v-if="row.fromState !== undefined" :color="row.fromState.color" :label="state" :title="state" />
      <template v-else>{{ state }}</template>
    </template>
    <template #cell-toState="{ row, text: state }">
      <UiColorMarker :color="row.toState.color" :label="state" :title="state" />
    </template>
    <template #cell-targetLocation="{ row, text: location }">
      {{ row.targetLocation === undefined ? '–' : location }}
    </template>
  </DataTable>
</template>

<style scoped>
.transition-action {
  display: flex;
  gap: var(--app-space-2);
  align-items: flex-start;
}

.transition-action__icon {
  display: inline-flex;
  flex: none;
}
</style>
