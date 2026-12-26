<script setup lang="ts">
import { nextTick, onMounted, shallowRef, useId, useTemplateRef } from 'vue';
import { keepingFocus } from '@/shared/composables/focusReturn';
import { useText } from '@/shared/i18n';
import { PageNote, RecordMessage, SectionHead, useRecordChanges, useRecordEditing } from '@/shared/record';
import {
  deleteTransition, TransitionCopyDialog, TransitionDialog, TransitionList, useTransitionLists, useTransitionText,
  type Transition,
} from '@/shared/transitions';
import { UiButton, UiMessage, type MenuEntry } from '@/shared/ui';
import { guardTabDialog } from './dialogGuard';
import type { ProductPage } from './productPage';
import type { Product } from './productsApi';

/**
 * W04.5, FM-ST-1: the tab "state changes": what the actions make of this product, with "also for …" (W09.3). Every
 * product has it, dishes and those that never expire too: the server refuses new ones only for an inactive product.
 */
const props = defineProps<{ product: Product; page: ProductPage }>();
const { t } = useText();
const text = useTransitionText();
const lists = useTransitionLists();
const LIST = { viewKey: 'products.transitions' };
const headingId = useId();

const table = useTemplateRef<{ reload(): Promise<void> }>('table');
async function refresh(): Promise<void> {
  props.page.entriesChanged();
  await table.value?.reload();
}
const changes = useRecordChanges({ refresh });
/** Without a state change: a new one. */
const editing = useRecordEditing<{ transition?: Transition; copies?: boolean }>(async () => {
  await nextTick(); // the dialog has closed
  await keepingFocus(refresh);
});
guardTabDialog(useTemplateRef<{ confirmDiscard(): Promise<boolean> }>('dialog'));

/** The products that got a copy last. */
const copiedTo = shallowRef<readonly string[]>([]);
async function copied(names: readonly string[]): Promise<void> {
  copiedTo.value = names;
  await editing.saved();
}
function open(entry: { transition?: Transition; copies?: boolean }): void {
  copiedTo.value = [];
  editing.open(entry);
}

function actions(transition: Transition): MenuEntry[] {
  return [
    { kind: 'action', id: 'edit', label: t('web.products.transitions.edit'), icon: 'edit',
      select: () => open({ transition }) },
    { kind: 'action', id: 'copy', label: t('web.states.transition.copy.action'),
      select: () => open({ transition, copies: true }) },
    { kind: 'action', id: 'delete', label: t('web.record.delete'), icon: 'delete',
      select: () => void changes.remove({ name: text.change(transition), version: transition.version,
        send: (headers) => deleteTransition(transition.id, headers), done: refresh, refresh }) },
  ];
}

const head = useTemplateRef<{ heading: HTMLElement | null }>('head');
onMounted(() => props.page.arrived(head.value?.heading ?? null));
</script>

<template>
  <section class="product-transitions" :aria-labelledby="headingId">
    <SectionHead :id="headingId" ref="head" :title="t('web.products.tab.transitions')">
      <UiButton v-if="page.canWrite && product.active" variant="secondary" icon="add"
        :label="t('web.products.transitions.add')" @click="open({})" />
    </SectionHead>
    <UiMessage v-if="editing.gone.value" :dismiss-label="t('web.list.dismiss')" @dismiss="editing.dismiss()">
      {{ t('web.states.transition.notFound') }}
    </UiMessage>
    <UiMessage v-if="copiedTo.length > 0" tone="info" politeness="polite" :dismiss-label="t('web.list.dismiss')"
      @dismiss="copiedTo = []">
      {{ t('web.states.transition.copy.done', [copiedTo.join(', ')]) }}
    </UiMessage>
    <RecordMessage :changes="changes" />
    <TransitionList ref="table" v-bind="LIST" :product-id="product.id" :lists="lists" :can-write="page.canWrite"
      :busy="changes.busy.value" :actions="actions" />
    <PageNote v-if="page.canWrite && !product.active">{{ t('web.products.transitions.inactive') }}</PageNote>
    <PageNote>
      {{ t('web.states.transition.explanation') }}
      <RouterLink :to="{ name: 'actionsStates' }">{{ t('web.products.transitions.toStates') }}</RouterLink>
    </PageNote>
    <TransitionCopyDialog v-if="editing.entry.value?.copies === true && editing.entry.value.transition !== undefined"
      :key="editing.opening.value" ref="dialog" :transition="editing.entry.value.transition" :lists="lists"
      @close="editing.close()" @copied="copied" @changed="refresh()" @gone="editing.deleted()" />
    <TransitionDialog v-else-if="editing.entry.value !== undefined" :key="editing.opening.value" ref="dialog"
      :product="product" :transition="editing.entry.value.transition" :lists="lists" @close="editing.close()"
      @saved="editing.saved()" @changed="refresh()" @gone="editing.deleted()" />
  </section>
</template>

<style scoped>
.product-transitions {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
  min-width: 0;
}
</style>
