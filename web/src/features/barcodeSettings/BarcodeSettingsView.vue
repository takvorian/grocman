<script setup lang="ts">
import { computed, nextTick, ref, shallowRef, useTemplateRef } from 'vue';
import { isFocusLost } from '@/shared/composables/focusReturn';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import {
  ListAndPanel, PageNote, RecordLink, RecordMessage, RecordOrderList, useChosenRecord, useRecordActions,
  useRecordSection, type OrderListHandle, type RecordPanelHandle,
} from '@/shared/record';
import { UiBadge, UiButton, UiIcon, UiMenuButton, UiMessage, UiPageHeader, type MenuEntry } from '@/shared/ui';
import { keyState, lacksCredential } from './credentials';
import ServiceCreateDialog from './ServiceCreateDialog.vue';
import { changedServiceBody, isShipped, serviceValues } from './serviceForm';
import ServicePanel from './ServicePanel.vue';
import {
  deleteService, loadService, loadServices, reorderServices, updateService, type BarcodeService,
} from './servicesApi';
import ServiceTestDialog from './ServiceTestDialog.vue';

/**
 * W23.3, FM-BC: the services of the barcode lookup, always shown in the order they are asked, with the chosen one beside
 * them. The tab needs SETTINGS_ADMIN (`SETTINGS_SECTION`), as every request here does: who sees the page may change it.
 */
const { t } = useText();
const format = useFormat();

type PanelHandle = RecordPanelHandle<BarcodeService> & { readonly unsaved: boolean };
const panel = useTemplateRef<PanelHandle>('panel');
const chosen = useChosenRecord<BarcodeService>('settingsBarcode', 'service', panel);
const order = useTemplateRef<OrderListHandle>('order');
const section = useRecordSection<BarcodeService>({ chosen, reload: async () => order.value?.settled() });
const { creating, revision, changes, refresh } = section;

/** The services as last read, for what the page says about all of them. */
const services = shallowRef<readonly BarcodeService[]>([]);
const noneActive = computed(() => services.value.length > 0 && services.value.every(({ active }) => !active));
let readings = 0;

async function load(signal: AbortSignal): Promise<BarcodeService[]> {
  readings += 1;
  const reading = readings;
  const loaded = await loadServices(signal);
  if (reading === readings) {
    services.value = loaded;
  }
  return loaded;
}

const actions = useRecordActions<BarcodeService>({
  chosen,
  section,
  isUsed: isShipped, // never deleted, only deactivated (D41 (d))
  remove: deleteService,
  activation: {
    inUseCode: 'BARCODE_PROVIDER_NOT_DELETABLE',
    load: loadService,
    save: (service, active) => updateService(service.id,
      { ...changedServiceBody(service, { ...serviceValues(service), active }), version: service.version }),
  },
});

const barcode = ref('');
/** The service being tested; `opening` gives each dialog a key of its own, so no late answer reaches the next one. */
const testing = shallowRef<{ service: BarcodeService; unsaved: boolean; opening: number }>();
let openings = 0;
/** The tested service was deleted by someone else. */
let testedIsGone = false;
const listArea = useTemplateRef<HTMLElement>('listArea');

function test(service: BarcodeService): void {
  openings += 1;
  testedIsGone = false;
  testing.value = { service, opening: openings, unsaved: service.id === chosen.id.value && panel.value?.unsaved === true };
}

function gone(): void {
  testedIsGone = true;
  void refresh();
}

/**
 * Q-UX-1: the dialog returns the focus to the control that opened it. With the service that control goes too, now or as
 * soon as the page has read again, so the list takes the focus.
 */
async function closeTest(): Promise<void> {
  testing.value = undefined;
  await nextTick();
  if (testedIsGone || isFocusLost()) {
    listArea.value?.focus({ preventScroll: true });
  }
}

function entries(service: BarcodeService): MenuEntry[] {
  return [{ kind: 'action', id: 'test', label: t('web.barcodeSettings.startTest'), select: () => test(service) },
    { kind: 'separator', id: 'test-separator' }, ...actions.entries(service)];
}

/** What a service needs and whether it is there, in words. */
const facts = computed(() => (service: BarcodeService): string[] => {
  const key = !service.needsKey && !service.keyStored ? t('web.barcodeSettings.key.unused')
    : keyState(service) === 'stored' ? t('web.barcodeSettings.key.stored') : t('web.barcodeSettings.key.missing');
  const headers = service.headers.length === 0 ? []
    : [t('web.barcodeSettings.headerCount', [format.number(service.headers.length)])];
  return [isShipped(service) ? t('web.barcodeSettings.kind.shipped') : t('web.barcodeSettings.kind.own'), key, ...headers];
});
</script>

<template>
  <UiPageHeader :title="t('web.barcodeSettings.title')">
    <template #actions>
      <UiButton icon="add" :label="t('web.barcodeSettings.new')" @click="creating = true" />
    </template>
  </UiPageHeader>
  <p class="barcode-services__intro">{{ t('web.barcodeSettings.intro') }}</p>
  <UiMessage v-if="noneActive" class="barcode-services__none" tone="info" politeness="polite">
    {{ t('web.barcodeSettings.noneActive') }}
  </UiMessage>
  <ListAndPanel>
    <template #list>
      <div ref="listArea" class="barcode-services__list" role="group" :aria-label="t('web.barcodeSettings.list')"
        tabindex="-1" data-focus-home>
        <RecordMessage :changes="changes" :actions="actions" />
        <RecordOrderList ref="order" :label="t('web.barcodeSettings.list')" :load="load" :save="reorderServices"
          :saved="section.orderSaved" :changes="changes" :revision="revision">
          <template #item="{ record, index, busy }">
            <span class="barcode-services__position">{{ format.number(index + 1) }}</span>
            <span class="barcode-services__texts">
              <span class="barcode-services__name">
                <RecordLink :chosen="chosen" :record-id="record.id">{{ record.name }}</RecordLink>
                <UiBadge v-if="!record.active" tone="muted">{{ t('web.barcodeSettings.inactive') }}</UiBadge>
                <UiBadge v-if="lacksCredential(record)" tone="warning">{{ t('web.barcodeSettings.incomplete') }}</UiBadge>
              </span>
              <span class="barcode-services__facts">{{ facts(record).join(' · ') }}</span>
            </span>
            <UiMenuButton :id="`barcode-service-actions-${record.id}`" :label="t('web.list.rowActions', [record.name])"
              :entries="entries(record)" :disabled="busy">
              <UiIcon name="more" />
            </UiMenuButton>
          </template>
        </RecordOrderList>
        <PageNote>{{ t('web.barcodeSettings.deleteHint') }}</PageNote>
      </div>
    </template>
    <template #panel>
      <ServicePanel v-if="chosen.param.value !== undefined" :key="chosen.param.value" ref="panel"
        :id-param="chosen.param.value" can-write :revision="revision" :changes="changes"
        :chosen-here="chosen.chosenHere.value" @changed="refresh()" @test="test" />
      <PageNote v-else placeholder>{{ t('web.barcodeSettings.choose') }}</PageNote>
    </template>
  </ListAndPanel>
  <ServiceCreateDialog :open="creating" @close="creating = false" @created="section.created" />
  <ServiceTestDialog v-if="testing !== undefined" :key="testing.opening" v-model:barcode="barcode"
    :service="testing.service" :unsaved="testing.unsaved" @close="closeTest" @gone="gone" />
</template>

<style scoped>
.barcode-services__intro {
  max-width: 60rem;
  margin: 0 0 var(--app-space-4);
}

.barcode-services__none {
  max-width: 60rem;
  margin-bottom: var(--app-space-4);
}

.barcode-services__list {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
  min-width: 0;
}

.barcode-services__position {
  min-width: 1.5rem;
  color: var(--app-text-muted);
  font-variant-numeric: tabular-nums;
  text-align: right;
}

.barcode-services__texts {
  display: flex;
  flex: 1 1 8rem;
  flex-direction: column;
  min-width: 0;
}

.barcode-services__name {
  display: flex;
  flex-wrap: wrap;
  gap: 0 var(--app-space-2);
  align-items: center;
}

.barcode-services__facts {
  color: var(--app-text-muted);
  font-size: 0.875rem;
}
</style>
