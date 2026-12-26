<script setup lang="ts">
import { computed, onMounted, onScopeDispose, ref } from 'vue';
import { onBeforeRouteUpdate, useRoute, useRouter } from 'vue-router';
import { useSessionStore } from '@/app/stores/session';
import { useDeletion } from '@/shared/composables/deletion';
import { confirmLeave, navigateAfterSave, type LeaveRequests } from '@/shared/form';
import { enumKey, textKey, useText } from '@/shared/i18n';
import { DataTable, listColumns, listHeaders, pageLocally, useListView } from '@/shared/list';
import { UiButton, UiMessage, UiPageHeader, type MenuEntry } from '@/shared/ui';
import KeyTypeCreateDialog from './KeyTypeCreateDialog.vue';
import KeyTypePanel from './KeyTypePanel.vue';
import { deleteKeyType, loadBookingTypes, loadKeyTypes, type KeyType } from './keysApi';
import type { BookingTypeResponse } from '@/api';

/**
 * W22: the key types (W22.1, W22.3) and the keys of the chosen type (W22.2, W22.4) side by side. Every signed-in user
 * reads them (D3); creating, changing, ordering and deleting needs KEYS_WRITE (Q-SEC-7: the actions are absent).
 */
const { t, locale } = useText();
const route = useRoute();
const router = useRouter();
const session = useSessionStore();
const deletion = useDeletion();
const canWrite = computed(() => session.holdsAny(['KEYS_WRITE']));
const creating = ref(false);
const bookingTypes = ref<BookingTypeResponse[]>([]);

/** The chosen key type (`?type=7`); `undefined` when none or not a valid id. */
const selectedId = computed(() => {
  const value = route.query.type;
  const id = typeof value === 'string' ? Number(value) : Number.NaN;
  return Number.isSafeInteger(id) && id > 0 ? id : undefined;
});

/** W00.7: switching to another type keeps the page (query), so the question about unsaved changes is asked here. */
onBeforeRouteUpdate((to, from) => (to.query.type === from.query.type ? true : confirmLeave()));

function usedFor(type: KeyType): string | null {
  if (type.usage === 'PRODUCT') {
    return t(enumKey('KeyUsage', 'PRODUCT'));
  }
  return type.bookingTypes.map((bookingType) => t(enumKey('BookingType', bookingType))).join(', ') || null;
}

const columns = listColumns<KeyType>()([
  { key: 'name', label: textKey('web.keys.types.name'), value: (type) => type.name, sortField: 'name',
    hideable: false },
  { key: 'usedFor', label: textKey('web.keys.types.usedFor'), value: usedFor, sortField: 'usedFor' },
  { key: 'keyCount', label: textKey('web.keys.types.keyCount'), type: 'number', value: (type) => type.keyCount,
    sortField: 'keyCount' },
  { key: 'usageCount', label: textKey('web.keys.types.usageCount'), type: 'number', value: (type) => type.usageCount,
    sortField: 'usageCount' },
  { key: 'required', label: textKey('web.keys.types.required'), type: 'boolean',
    value: (type) => (type.usage === 'PRODUCT' ? null : type.required) },
  { key: 'shipped', label: textKey('web.keys.types.shipped'), type: 'boolean', value: (type) => type.system,
    hiddenByDefault: true },
]);

/** Leaving the page cancels its request (the list does the same), so a page left behind reports no failure. */
const leaving = new AbortController();
onScopeDispose(() => leaving.abort());

async function refreshBookingTypes(): Promise<void> {
  bookingTypes.value = await loadBookingTypes(leaving.signal);
}

function forget(id: number): void {
  if (selectedId.value === id) {
    void router.replace({ name: 'keys' });
  }
}

/**
 * W22.3, FM-K-2: shipped key types cannot be deleted, so they have no delete action. Q-SEC-7: read per row, so the
 * actions follow a permission gained or lost at the next refresh of the user.
 */
function actions(type: KeyType): MenuEntry[] {
  if (!canWrite.value || type.system) {
    return [];
  }
  return [{ kind: 'action', id: 'delete', label: t('web.keys.types.delete'), icon: 'delete',
    select: () => void deletion.remove({ name: type.name, version: type.version,
      send: (headers) => deleteKeyType(type.id, headers),
      done: async () => {
        forget(type.id);
        await Promise.all([types.reload(), refreshBookingTypes()]);
      },
      refresh: () => types.reload() }) }];
}

const types = useListView({
  viewKey: 'keys.keyTypes',
  title: textKey('web.keys.types.title'),
  columns,
  rowKey: (type) => type.id,
  rowActions: actions,
  showRowActions: () => canWrite.value,
  load: async (query, signal) => pageLocally(await loadKeyTypes(signal, listHeaders(query)), query, { columns },
    locale.value),
});

async function refreshAll(): Promise<void> {
  await Promise.all([types.reload(), refreshBookingTypes()]);
}

/**
 * M1-W0 (4): a link or Back the user chose while the dialog saved wins over showing the new key type. The lists are
 * read again in any case: Back may only lead to another key type (`?type=`), which keeps this page.
 */
async function created(type: KeyType, save: LeaveRequests): Promise<void> {
  creating.value = false;
  await navigateAfterSave(save, router, { name: 'keys', query: { type: String(type.id) } });
  await refreshAll();
}

onMounted(refreshBookingTypes);
</script>

<template>
  <UiPageHeader :title="t('web.keys.title')">
    <template v-if="canWrite" #actions>
      <UiButton icon="add" :label="t('web.keys.newType')" @click="creating = true" />
    </template>
  </UiPageHeader>
  <UiMessage v-if="!canWrite" class="keys__read-only" tone="info">
    {{ t('web.keys.readOnly', [t(enumKey('Permission', 'KEYS_WRITE'))]) }}
  </UiMessage>
  <div class="keys">
    <section class="keys__types">
      <UiMessage v-if="deletion.message.value !== undefined" :dismiss-label="t('web.list.dismiss')"
        @dismiss="deletion.dismiss()">
        {{ deletion.message.value }}
      </UiMessage>
      <DataTable :list="types">
        <template #cell-name="{ row, text }">
          <RouterLink :to="{ name: 'keys', query: { type: String(row.id) } }"
            :aria-current="row.id === selectedId ? 'true' : undefined" class="keys__type-link">
            {{ text }}
          </RouterLink>
        </template>
      </DataTable>
      <p class="keys__note">{{ t('web.keys.types.note') }}</p>
    </section>
    <KeyTypePanel v-if="selectedId !== undefined" :key="selectedId" :type-id="selectedId"
      :booking-types="bookingTypes" :can-write="canWrite" @changed="refreshAll" />
    <p v-else class="keys__choose">{{ t('web.keys.choose') }}</p>
  </div>
  <KeyTypeCreateDialog v-if="canWrite" :open="creating" :booking-types="bookingTypes" :refresh="refreshAll"
    @close="creating = false" @created="created" />
</template>

<style scoped>
.keys {
  display: grid;
  gap: var(--app-space-4);
  align-items: start;
}

/* Q-UX-1: side by side where both fit, one above the other below (768 px tablets). */
@media (min-width: 75rem) {
  .keys {
    grid-template-columns: minmax(0, 5fr) minmax(0, 6fr);
  }
}

.keys__read-only {
  margin-bottom: var(--app-space-4);
}

.keys__types {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
  min-width: 0;
}

.keys__type-link[aria-current='true'] {
  font-weight: 700;
  text-decoration-thickness: 2px;
}

.keys__note {
  margin: 0;
  padding: var(--app-space-3);
  color: var(--app-text);
  background: var(--app-surface);
  border-left: 4px solid var(--app-nav-marker);
  border-radius: var(--app-radius);
}

.keys__choose {
  margin: 0;
  padding: var(--app-space-5);
  color: var(--app-text-muted);
  text-align: center;
  background: var(--app-surface);
  border: 1px dashed var(--app-border-strong);
  border-radius: var(--app-radius);
}
</style>
