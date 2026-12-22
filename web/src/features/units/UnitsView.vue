<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { onBeforeRouteUpdate, useRoute, useRouter } from 'vue-router';
import { api, call } from '@/api';
import { useSessionStore } from '@/app/stores/session';
import { useDeletion } from '@/shared/composables/deletion';
import { confirmLeave, navigateAfterSave, parseRecordId, type LeaveRequests } from '@/shared/form';
import { enumKey, textKey, useText } from '@/shared/i18n';
import { UNIT_KINDS } from '@/shared/i18n/dynamicKeys';
import {
  booleanFilter, choiceFilter, DataTable, listColumns, listHeaders, pageParams, useListView,
} from '@/shared/list';
import { UiButton, UiMessage, UiPageHeader, type MenuEntry } from '@/shared/ui';
import ConversionDialog from './ConversionDialog.vue';
import ConversionList from './ConversionList.vue';
import UnitCreateDialog from './UnitCreateDialog.vue';
import UnitPanel from './UnitPanel.vue';
import { deleteUnit, type ConversionEntry, type Unit, type UnitKind } from './unitsApi';

/**
 * W07: the units (W07.1), beside them the chosen one with its conversions (W07.2), the global conversions of all units
 * (W07.3) and how a conversion is found (W07.4). Creating, changing and deleting needs MASTERDATA_WRITE (Q-SEC-7: the
 * actions are absent).
 */
const { t } = useText();
const route = useRoute();
const router = useRouter();
const session = useSessionStore();
const deletion = useDeletion();
const canWrite = computed(() => session.holdsAny(['MASTERDATA_WRITE']));
const creating = ref(false);
/** Counts the changes of units and conversions: they show up in each other's lists and counts, so all read again. */
const revision = ref(0);

/** The chosen unit as the address names it (`?unit=7`); an id no unit has is shown as "no longer exists". */
const unitParam = computed(() => (typeof route.query.unit === 'string' ? route.query.unit : undefined));
const selectedId = computed(() => parseRecordId(unitParam.value));

/** What the panel of the chosen unit offers. */
const panel = ref<{ reveal(): void; discardInput(): void } | null>(null);
/** Q-UX-1: a unit chosen on the page gets the focus once shown; the one the page was opened with does not. */
const chosenHere = ref(false);
watch(unitParam, () => {
  chosenHere.value = true;
});

/** The link of the unit already shown changes nothing in the address, but leads to it all the same. */
function revealAgain(unit: Unit): void {
  if (unit.id === selectedId.value) {
    panel.value?.reveal();
  }
}

/** W00.7: switching to another unit keeps the page (query), so the question about unsaved changes is asked here. */
onBeforeRouteUpdate((to, from) => (to.query.unit === from.query.unit ? true : confirmLeave()));

/** In rem: a long name wraps instead of widening the list beside the panel (Q-UX-1). */
const NAME_WIDTH = { min: 5.5, max: 14 };
const ABBREVIATION_WIDTH = { min: 4, max: 8 };

const columns = listColumns<Unit>()([
  { key: 'name', label: textKey('web.units.unit.name'), value: (unit) => unit.name, sortField: 'name',
    hideable: false, width: NAME_WIDTH },
  // the API cannot sort by the plural
  { key: 'namePlural', label: textKey('web.units.unit.namePlural'), value: (unit) => unit.namePlural,
    width: NAME_WIDTH },
  { key: 'abbreviation', label: textKey('web.units.unit.abbreviation'), value: (unit) => unit.abbreviation,
    sortField: 'abbreviation', width: ABBREVIATION_WIDTH },
  { key: 'kind', label: textKey('web.units.unit.kind'), value: (unit) => t(enumKey('UnitKind', unit.kind)),
    sortField: 'kind' },
  { key: 'decimals', label: textKey('web.units.unit.decimalsColumn'), type: 'number', value: (unit) => unit.decimals,
    sortField: 'decimals' },
  { key: 'active', label: textKey('web.units.unit.active'), type: 'boolean', value: (unit) => unit.active,
    sortField: 'active' },
  { key: 'usageCount', label: textKey('web.units.unit.usageCount'), type: 'number', value: (unit) => unit.usageCount,
    hiddenByDefault: true },
]);

/** W07.4: a unit in use cannot be deleted, only deactivated; its delete action is therefore absent. */
function actions(unit: Unit): MenuEntry[] {
  if (!canWrite.value || unit.usageCount > 0) {
    return [];
  }
  return [{ kind: 'action', id: 'delete', label: t('web.units.unit.delete'), icon: 'delete',
    select: () => void deletion.remove({ name: unit.name, version: unit.version,
      send: (headers) => deleteUnit(unit.id, headers),
      done: async () => {
        // the unit is dropped first: nothing asks about its input or reads it again
        if (selectedId.value === unit.id) {
          panel.value?.discardInput();
          await router.replace({ name: 'units' });
        }
        await refresh();
      },
      refresh: () => refresh() }) }];
}

const units = useListView({
  viewKey: 'units.list',
  title: textKey('web.nav.units'),
  search: textKey('web.units.search'),
  columns,
  rowKey: (unit) => unit.id,
  compact: true,
  isSelected: (unit) => unit.id === selectedId.value,
  rowActions: actions,
  showRowActions: () => canWrite.value,
  filters: {
    kind: choiceFilter(textKey('web.units.unit.kind'),
      () => UNIT_KINDS.map((kind) => ({ value: kind, label: t(enumKey('UnitKind', kind)) }))),
    active: booleanFilter(textKey('web.units.unit.active'),
      { yes: textKey('web.units.activeOnly'), no: textKey('web.units.inactiveOnly') }),
  },
  load: (query, signal) => call(api.listUnits({
    query: { ...pageParams(query), q: query.search || undefined,
      kind: (query.filters.kind || undefined) as UnitKind | undefined, active: query.filters.active ?? undefined },
    signal, headers: listHeaders(query),
  })),
});

function refresh(options?: { toFirstPage: boolean }): Promise<void> {
  revision.value += 1;
  return units.reload(options);
}

/** M1-W0 (4): a link or Back the user chose while the dialog saved wins over showing the new unit. */
async function created(unit: Unit, save: LeaveRequests): Promise<void> {
  creating.value = false;
  await navigateAfterSave(save, router, { name: 'units', query: { unit: String(unit.id) } });
  await refresh({ toFirstPage: true });
}

/** What the conversion dialog edits; it is open at once, so nothing else can be started while it loads the units. */
const editing = ref<ConversionEntry>();
/** Counts the openings: each gets a dialog of its own, so an answer meant for one never reaches the next. */
const opening = ref(0);
const conversionGone = ref(false);

function openConversion(entry: ConversionEntry): void {
  conversionGone.value = false;
  opening.value += 1;
  editing.value = entry;
}

function conversionSaved(): Promise<void> {
  editing.value = undefined;
  return refresh();
}

function conversionDeleted(): Promise<void> {
  editing.value = undefined;
  conversionGone.value = true;
  return refresh();
}
</script>

<template>
  <UiPageHeader :title="t('web.nav.units')">
    <template v-if="canWrite" #actions>
      <UiButton icon="add" :label="t('web.units.new')" @click="creating = true" />
    </template>
  </UiPageHeader>
  <UiMessage v-if="!canWrite" class="units__read-only" tone="info">
    {{ t('web.units.readOnly', [t(enumKey('Permission', 'MASTERDATA_WRITE'))]) }}
  </UiMessage>
  <div class="units">
    <section class="units__column">
      <UiMessage v-if="deletion.message.value !== undefined" :dismiss-label="t('web.list.dismiss')"
        @dismiss="deletion.dismiss()">
        {{ deletion.message.value }}
      </UiMessage>
      <DataTable :list="units">
        <template #cell-name="{ row, text }">
          <RouterLink :to="{ name: 'units', query: { unit: String(row.id) } }"
            :aria-current="row.id === selectedId ? 'true' : undefined" class="units__link"
            @click.exact="revealAgain(row)">
            {{ text }}
          </RouterLink>
        </template>
      </DataTable>
      <p class="units__note">{{ t('web.units.deleteHint') }}</p>
    </section>
    <div class="units__column">
      <UiMessage v-if="conversionGone" :dismiss-label="t('web.list.dismiss')" @dismiss="conversionGone = false">
        {{ t('web.units.conversions.gone') }}
      </UiMessage>
      <UnitPanel v-if="unitParam !== undefined" :key="unitParam" ref="panel" v-slot="{ unit }" :unit-param="unitParam"
        :can-write="canWrite" :revision="revision" :chosen-here="chosenHere" @changed="refresh()">
        <ConversionList :unit="unit" :can-write="canWrite" :revision="revision"
          @add="openConversion({ fromUnit: unit })" @edit="openConversion({ conversion: $event })"
          @changed="refresh()" />
      </UnitPanel>
      <p v-else class="units__choose">{{ t('web.units.choose') }}</p>
      <ConversionList :can-write="canWrite" :revision="revision" @add="openConversion({})"
        @edit="openConversion({ conversion: $event })" @changed="refresh()" />
      <p class="units__note">{{ t('web.units.conversions.resolution') }}</p>
    </div>
  </div>
  <template v-if="canWrite">
    <UnitCreateDialog :open="creating" @close="creating = false" @created="created" />
    <ConversionDialog v-if="editing !== undefined" :key="opening" :entry="editing" @close="editing = undefined"
      @saved="conversionSaved" @changed="refresh()" @gone="conversionDeleted" />
  </template>
</template>

<style scoped>
.units {
  display: grid;
  gap: var(--app-space-4);
  align-items: start;
}

/* Q-UX-1: side by side where both fit (the list with all its columns takes the larger share), one above the other below (768 px tablets). */
@media (min-width: 80rem) {
  .units {
    grid-template-columns: minmax(0, 3fr) minmax(0, 2fr);
  }
}

.units__read-only {
  margin-bottom: var(--app-space-4);
}

.units__column {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
  min-width: 0;
}

.units__link[aria-current='true'] {
  font-weight: 700;
  text-decoration-thickness: 2px;
}

.units__note {
  margin: 0;
  padding: var(--app-space-3);
  color: var(--app-text);
  background: var(--app-surface);
  border-left: 4px solid var(--app-nav-marker);
  border-radius: var(--app-radius);
}

.units__choose {
  margin: 0;
  padding: var(--app-space-5);
  color: var(--app-text-muted);
  text-align: center;
  background: var(--app-surface);
  border: 1px dashed var(--app-border-strong);
  border-radius: var(--app-radius);
}
</style>
