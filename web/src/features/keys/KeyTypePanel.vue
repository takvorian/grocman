<script setup lang="ts">
import { computed, onMounted, ref, shallowRef, useId } from 'vue';
import { isApiError, type BookingTypeResponse } from '@/api';
import { useDeletion } from '@/shared/composables/deletion';
import { keepingFocus } from '@/shared/composables/focusReturn';
import {
  FormActions, FormStatus, maxLength, required, TRY_AGAIN, useForm, useStoredMessages, type FormState, type StoredText,
} from '@/shared/form';
import { useFormat } from '@/shared/format';
import { enumKey, textKey, useText } from '@/shared/i18n';
import {
  moveItem, UiBadge, UiButton, UiCheckbox, UiColorMarker, UiIcon, UiMenuButton, UiMessage, UiMultiSelect, UiOrderableList,
  UiTextField, type MenuEntry, type OrderableTexts,
} from '@/shared/ui';
import { useBookingTypeOptions } from './bookingTypeChoice';
import KeyDialog from './KeyDialog.vue';
import {
  deleteKey, isConflict, isNotFound, keyChange, loadKeys, loadKeyType, noticingNotFound, reorderKeys, updateKey,
  updateKeyType,
  type BookingType, type Key, type KeyType,
} from './keysApi';
import { KEY_TYPE_NAME_MAX_LENGTH } from './limits';

/**
 * W22.1–W22.4: one key type – its name, booking types and "required" (a form of its own) – and its keys in their
 * order with colour, default, active and use count. Each change of a key is one request (the API saves keys one by
 * one); a refusal (409, 422) shows the server's reason and the keys are read again, so the page shows the real state.
 */
const props = defineProps<{ typeId: number; bookingTypes: readonly BookingTypeResponse[]; canWrite: boolean }>();
const emit = defineEmits<{ changed: [] }>();
const { t, locale } = useText();
const messages = useStoredMessages();
const format = useFormat();
const deletion = useDeletion();
const headingId = useId();

const keyType = ref<KeyType>();
const keys = ref<Key[]>([]);
const status = ref<'loading' | 'ready' | 'gone'>('loading');
/**
 * A change of the keys runs (a key, the order, a deletion): until it is answered the order cannot be moved and the key
 * menus are disabled, visibly, so no change is sent with outdated versions and none is dropped unseen.
 */
const changing = ref(false);
const busy = computed(() => changing.value || deletion.busy.value);
const keysMessage = shallowRef<StoredText>();
const editing = ref<{ key?: Key }>();

interface KeyTypeForm {
  name: string;
  bookingTypes: BookingType[];
  required: boolean;
}

const EMPTY: KeyTypeForm = { name: '', bookingTypes: [], required: false };

function toForm(type: KeyType): FormState<KeyTypeForm> {
  return { values: { name: type.name, bookingTypes: [...type.bookingTypes], required: type.required },
    version: type.version };
}

async function loadType(): Promise<void> {
  try {
    const type = await loadKeyType(props.typeId);
    keyType.value = type;
    const state = toForm(type);
    form.load(state.values, state.version);
  } catch (error) {
    if (isNotFound(error)) {
      typeGone();
      return;
    }
    throw error;
  }
}

/** W22.1: the key type no longer exists (someone else deleted it): say so, close its dialog, read the list again. */
function typeGone(): void {
  if (status.value === 'gone') {
    return;
  }
  status.value = 'gone';
  editing.value = undefined;
  form.reset();
  emit('changed');
}

/**
 * A request of this type answered 404: either the type is gone or the key it named. The type is read once more to
 * tell which; a key that is gone is said above the keys, which are read again.
 */
async function afterNotFound(): Promise<void> {
  editing.value = undefined;
  try {
    await loadKeyType(props.typeId);
  } catch (error) {
    if (isNotFound(error)) {
      typeGone();
      return;
    }
    throw error;
  }
  keysMessage.value = { key: textKey('web.keys.keys.gone') };
  await reloadKeys();
}

const form = useForm({
  id: 'key-type',
  initial: EMPTY,
  rules: { name: [required(), maxLength(KEY_TYPE_NAME_MAX_LENGTH)] },
  labels: { bookingTypes: textKey('web.keys.type.bookingTypes'), required: textKey('web.keys.type.required') },
  unordered: ['bookingTypes'],
  save: (values, { version }) => noticingNotFound(() => updateKeyType(props.typeId, {
    name: values.name.trim(), bookingTypes: isBooking.value ? values.bookingTypes : [],
    required: isBooking.value && values.required, version,
  }), typeGone),
  saved: (type) => {
    keyType.value = type;
    emit('changed');
    return toForm(type);
  },
  reload: loadType,
});

const isBooking = computed(() => keyType.value?.usage === 'BOOKING');
const bookingTypeOptions = useBookingTypeOptions(() => props.bookingTypes, props.typeId);
const hasActiveKey = computed(() => keys.value.some((key) => key.active));
/** D18 d: "required" can be set only once the type has an active key (the server refuses it otherwise). */
const requiredLocked = computed(() => !hasActiveKey.value && !form.values.required);
/** FM-BK-4, D18 d: the only active key of a required type can be neither deactivated nor deleted. */
const lastActiveKey = computed(() => {
  const active = keys.value.filter((key) => key.active);
  return keyType.value?.required === true && active.length === 1 ? active[0] : undefined;
});
const bookingTypeNames = computed(() => (keyType.value?.bookingTypes ?? [])
  .map((bookingType) => t(enumKey('BookingType', bookingType))).join(', '));

async function reloadKeys(): Promise<void> {
  try {
    keys.value = await loadKeys(props.typeId);
  } catch (error) {
    if (!isNotFound(error)) {
      throw error;
    }
    typeGone();
  }
}

onMounted(async () => {
  await loadType();
  if (status.value !== 'gone') {
    await reloadKeys();
    status.value = 'ready';
  }
});

/**
 * Runs one change of the keys. A refusal of the server (4xx with a reason) is shown above the keys and the keys are
 * read again; someone else's change (409) says so. Anything else goes on to the global handler. The focus stays with
 * the control that started it.
 */
async function change(action: () => Promise<void>): Promise<void> {
  if (busy.value) {
    return;
  }
  await keepingFocus(async () => {
    changing.value = true;
    keysMessage.value = undefined;
    deletion.dismiss();
    const language = locale.value; // of the server's message in the answer
    try {
      await action();
    } catch (error) {
      await changeRefused(error, language);
    } finally {
      changing.value = false;
    }
  });
}

/** `language`: that of the page when the request was sent. */
async function changeRefused(error: unknown, language: string): Promise<void> {
  if (!isApiError(error) || error.status < BAD_REQUEST || error.status >= SERVER_ERROR) {
    throw error;
  }
  if (isNotFound(error)) {
    await afterNotFound();
    return;
  }
  keysMessage.value = isConflict(error) ? { key: textKey('web.keys.keys.conflict') } : { text: error.detail, language };
  await reloadKeys();
}

const BAD_REQUEST = 400;
const SERVER_ERROR = 500;

/** FM-K-3: one default per type; the server takes it from the previous default, so all keys are read again. */
function setDefault(key: Key, isDefault: boolean): Promise<void> {
  return change(async () => {
    await updateKey(key, keyChange(key, { isDefault }));
    await reloadKeys();
  });
}

/** FM-K-3: an inactive key is no default, so deactivating the default also takes the default away. */
function setActive(key: Key, active: boolean): Promise<void> {
  return change(async () => {
    await updateKey(key, keyChange(key, { active, isDefault: active && key.isDefault }));
    await reloadKeys();
  });
}

/** W00.7: deleting asks first; question and request count as a change of the keys (`busy`). */
async function remove(key: Key): Promise<void> {
  if (busy.value) {
    return;
  }
  keysMessage.value = undefined;
  await deletion.remove({ name: key.name, version: key.version, send: (headers) => deleteKey(key, headers),
    done: async () => {
      await reloadKeys();
      emit('changed');
    },
    refresh: reloadKeys });
}

/**
 * W22.2: the new order is shown at once and sent. A refusal (4xx) says why and shows the keys as they are now; any
 * other failure (5xx, lost connection) puts the previous order back, since nothing is read again then.
 */
function move(from: number, to: number): Promise<void> {
  if (busy.value) {
    return Promise.resolve(); // the list refuses moves while busy; the page does not rely on it
  }
  const previous = keys.value;
  const reordered = moveItem(previous, from, to);
  keys.value = reordered;
  return change(async () => {
    try {
      keys.value = await reorderKeys(props.typeId, reordered);
    } catch (error) {
      keys.value = previous;
      throw error;
    }
  });
}

/** FM-K-3: a key that is used cannot be deleted, only deactivated; its delete action is therefore absent. */
function actions(key: Key): MenuEntry[] {
  const entries: MenuEntry[] = [
    { kind: 'action', id: 'edit', label: t('web.keys.keys.edit'), icon: 'edit',
      select: () => { editing.value = { key }; } },
  ];
  if (key.active) {
    entries.push(key.isDefault
      ? { kind: 'action', id: 'removeDefault', label: t('web.keys.keys.removeDefault'),
        select: () => void setDefault(key, false) }
      : { kind: 'action', id: 'makeDefault', label: t('web.keys.keys.makeDefault'), icon: 'defaultChoice',
        select: () => void setDefault(key, true) });
  }
  const lastActive = key.id === lastActiveKey.value?.id;
  if (!key.active) {
    entries.push({ kind: 'action', id: 'activate', label: t('web.keys.keys.activate'),
      select: () => void setActive(key, true) });
  } else if (!lastActive) {
    entries.push({ kind: 'action', id: 'deactivate', label: t('web.keys.keys.deactivate'),
      select: () => void setActive(key, false) });
  }
  if (key.usageCount === 0 && !lastActive) {
    entries.push({ kind: 'separator', id: 'separator' },
      { kind: 'action', id: 'delete', label: t('web.keys.keys.delete'), icon: 'delete', select: () => void remove(key) });
  }
  return entries;
}

const orderTexts = computed<OrderableTexts>(() => ({
  handle: (name) => t('web.keys.order.handle', [name]),
  moveUp: (name) => t('web.keys.order.moveUp', [name]),
  moveDown: (name) => t('web.keys.order.moveDown', [name]),
  instructions: t('web.keys.order.instructions'),
  picked: (name, position, count) => t('web.keys.order.picked', [name, position, count]),
  moved: (name, position, count) => t('web.keys.order.moved', [name, position, count]),
  dropped: (name, position, count) => t('web.keys.order.dropped', [name, position, count]),
  cancelled: (name, position, count) => t('web.keys.order.cancelled', [name, position, count]),
}));

async function keySaved(): Promise<void> {
  editing.value = undefined;
  await reloadKeys();
  emit('changed');
}

async function currentKey(id: number): Promise<Key | undefined> {
  await reloadKeys();
  return keys.value.find((key) => key.id === id);
}

function closeKeyDialog(): void {
  editing.value = undefined;
}

async function submit(): Promise<void> {
  await form.submit();
}
</script>

<template>
  <section class="key-type" :aria-labelledby="headingId" tabindex="-1" data-focus-home>
    <h2 :id="headingId" class="key-type__heading">
      {{ keyType === undefined ? t('web.keys.type.loading') : t('web.keys.type.heading', [keyType.name]) }}
    </h2>
    <p v-if="status === 'gone'" role="alert">{{ t('web.keys.type.notFound') }}</p>
    <template v-else-if="keyType !== undefined">
      <p v-if="keyType.system" class="key-type__hint">{{ t('web.keys.type.shippedNote') }}</p>
      <form v-if="canWrite" class="key-type__form" novalidate @submit.prevent="submit">
        <UiTextField v-bind="form.bind('name')" :label="t('web.keys.type.name')" required />
        <template v-if="isBooking">
          <UiMultiSelect v-bind="form.bind<readonly string[]>('bookingTypes')" :label="t('web.keys.type.bookingTypes')"
            :options="bookingTypeOptions" />
          <small v-if="bookingTypeOptions.length === 0" class="key-type__hint">{{ t('web.keys.type.noFreeBookingTypes') }}</small>
          <div>
            <UiCheckbox v-bind="form.bind<boolean>('required')" :label="t('web.keys.type.required')"
              :disabled="requiredLocked" />
            <small v-if="requiredLocked" class="key-type__hint">
              {{ t('web.keys.type.requiredNeedsKey') }}
            </small>
          </div>
        </template>
        <p v-else class="key-type__hint">{{ t('web.keys.type.productUsage') }}</p>
        <FormStatus :form="form" />
        <FormActions :form="form" @cancel="form.reset()" />
      </form>
      <dl v-else class="key-type__facts">
        <dt>{{ t('web.keys.type.usage') }}</dt>
        <dd>{{ t(enumKey('KeyUsage', keyType.usage)) }}</dd>
        <template v-if="isBooking">
          <dt>{{ t('web.keys.type.bookingTypes') }}</dt>
          <dd>{{ bookingTypeNames || t('web.keys.type.noBookingTypes') }}</dd>
          <dt>{{ t('web.keys.types.required') }}</dt>
          <dd>{{ keyType.required ? t('web.list.yes') : t('web.list.no') }}</dd>
        </template>
      </dl>

      <div class="key-type__keys-head">
        <h3>{{ t('web.keys.keys.heading') }}</h3>
        <UiButton v-if="canWrite" variant="secondary" icon="add" :label="t('web.keys.keys.add')" :disabled="busy"
          @click="editing = {}" />
      </div>
      <UiMessage v-if="keysMessage !== undefined" :dismiss-label="t('web.list.dismiss')"
        @dismiss="keysMessage = undefined">
        {{ messages.text(keysMessage, TRY_AGAIN) }}
      </UiMessage>
      <UiMessage v-if="deletion.message.value !== undefined" :dismiss-label="t('web.list.dismiss')"
        @dismiss="deletion.dismiss()">
        {{ deletion.message.value }}
      </UiMessage>
      <p v-if="status === 'loading'" class="key-type__hint">{{ t('web.keys.keys.loading') }}</p>
      <p v-else-if="keys.length === 0" class="key-type__hint">{{ t('web.keys.keys.empty') }}</p>
      <UiOrderableList v-else :items="keys" :item-key="(key) => key.id" :item-name="(key) => key.name"
        :label="t('web.keys.keys.listLabel', [keyType.name])" :texts="orderTexts" :editable="canWrite" :busy="busy"
        @move="move">
        <template #item="{ item }">
          <div class="key-row">
            <UiColorMarker class="key-row__marker" :color="item.color" :label="item.name" />
            <span class="key-row__color">{{ item.color }}</span>
            <UiBadge v-if="item.isDefault" tone="accent" class="key-row__flag">
              <UiIcon name="defaultChoice" /> {{ t('web.keys.keys.default') }}
            </UiBadge>
            <UiBadge v-if="!item.active" tone="muted">{{ t('web.keys.keys.inactive') }}</UiBadge>
            <span v-if="isBooking" class="key-row__count">
              {{ t('web.keys.keys.bookings', [format.number(item.usageCount)]) }}
            </span>
            <span v-else class="key-row__count">{{ t('web.keys.keys.products', [format.number(item.usageCount)]) }}</span>
            <UiMenuButton v-if="canWrite" :id="`key-actions-${item.id}`" :label="t('web.list.rowActions', [item.name])"
              :entries="actions(item)" :disabled="busy">
              <UiIcon name="more" />
            </UiMenuButton>
          </div>
        </template>
      </UiOrderableList>
      <p v-if="canWrite && lastActiveKey !== undefined" class="key-type__hint">
        {{ t('web.keys.keys.lastActive', [lastActiveKey.name]) }}
      </p>
      <p class="key-type__hint">{{ t('web.keys.keys.deleteHint') }}</p>
    </template>
    <KeyDialog v-if="canWrite" :open="editing !== undefined" :key-type-id="typeId" :key-to-edit="editing?.key"
      :refresh="() => currentKey(editing?.key?.id ?? 0)" @close="closeKeyDialog" @saved="keySaved"
      @not-found="afterNotFound" />
  </section>
</template>

<style scoped>
.key-type {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
  min-width: 0;
  padding: var(--app-space-4);
  background: var(--app-surface);
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
}

.key-type__heading {
  margin: 0;
  font-size: 1.125rem;
}

.key-type__form {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
}

.key-type__hint {
  margin: 0;
  color: var(--app-text-muted);
  font-size: 0.875rem;
}

.key-type__facts {
  display: grid;
  grid-template-columns: max-content 1fr;
  gap: var(--app-space-1) var(--app-space-4);
  margin: 0;
}

.key-type__facts dt {
  color: var(--app-text-muted);
}

.key-type__facts dd {
  margin: 0;
}

.key-type__keys-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--app-space-3);
}

.key-type__keys-head h3 {
  margin: 0;
  font-size: 1rem;
}

.key-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--app-space-2) var(--app-space-3);
}

.key-row__marker {
  flex: 0 1 auto;
}

.key-row__color {
  color: var(--app-text-muted);
  font-size: 0.8125rem;
  font-variant-numeric: tabular-nums;
}

.key-row__flag {
  display: inline-flex;
  align-items: center;
  gap: var(--app-space-1);
}

.key-row__count {
  margin-left: auto;
  color: var(--app-text-muted);
  font-size: 0.8125rem;
  font-variant-numeric: tabular-nums;
}
</style>
