<script setup lang="ts">
import { computed, watch } from 'vue';
import { FormActions, FormStatus, maxLength, pattern, required, useForm, type Validator } from '@/shared/form';
import { textKey, useText } from '@/shared/i18n';
import { HEX_COLOR, UiCheckbox, UiColorField, UiColorMarker, UiDialog, UiTextField } from '@/shared/ui';
import { createKey, noticingNotFound, updateKey, type Key } from './keysApi';
import { waitForSavesBeforeLeaving } from './savesInFlight';
import { KEY_NAME_MAX_LENGTH, NEW_KEY_COLOR } from './limits';

/**
 * W22.2: a key of a type, new (`keyToEdit` absent) or changed: name (unique within the type, D18 e), colour with its
 * marker as preview (FM-K-1), active and default (FM-K-3: one default per type, never an inactive one). A new default
 * replaces the previous one on the server; the page reloads the keys after saving.
 */
const props = defineProps<{
  open: boolean;
  keyTypeId: number;
  keyToEdit?: Key;
  /** After a 409: the key as it is now (the page reloads the keys); `undefined` when it is gone. */
  refresh: () => Promise<Key | undefined>;
}>();
/** `notFound`: the key or its type is gone (404); the page finds out which and closes the dialog. */
const emit = defineEmits<{ close: []; saved: [key: Key]; notFound: [] }>();
const { t } = useText();

interface KeyForm {
  name: string;
  color: string;
  active: boolean;
  isDefault: boolean;
}

const EMPTY: KeyForm = { name: '', color: NEW_KEY_COLOR, active: true, isDefault: false };

/** FM-K-3: the default must be active (the server says so too: DEFAULT_KEY_INACTIVE). */
const defaultNeedsActive: Validator = (value, { values }) => (value === true && !(values as KeyForm).active
  ? { code: 'DEFAULT_KEY_INACTIVE', key: textKey('web.keys.key.defaultInactive') } : undefined);

const form = useForm({
  id: 'key',
  initial: EMPTY,
  rules: {
    name: [required(), maxLength(KEY_NAME_MAX_LENGTH)],
    color: [required(), pattern(HEX_COLOR, textKey('web.keys.key.colorInvalid'))],
    isDefault: [defaultNeedsActive],
  },
  save: (values, { version }) => {
    const body = { ...values, name: values.name.trim() };
    const edited = props.keyToEdit;
    return noticingNotFound(() => (edited === undefined ? createKey(props.keyTypeId, body)
      : updateKey(edited, { ...body, version })), () => emit('notFound'));
  },
  reload: async () => {
    const current = await props.refresh();
    if (current === undefined) {
      emit('close');
    } else {
      form.load(valuesOf(current), current.version);
    }
  },
});

waitForSavesBeforeLeaving(form.busy);

function valuesOf(key: Key): KeyForm {
  return { name: key.name, color: key.color, active: key.active, isDefault: key.isDefault };
}

const title = computed(() => (props.keyToEdit === undefined ? t('web.keys.key.newTitle')
  : t('web.keys.key.editTitle', [props.keyToEdit.name])));
const previewLabel = computed(() => form.values.name.trim() || t('web.keys.key.previewEmpty'));

watch(() => props.open, (open) => {
  if (open) {
    const key = props.keyToEdit;
    form.load(key === undefined ? EMPTY : valuesOf(key), key?.version);
  }
}, { immediate: true });

/** Unchecking "active" also unchecks "default", which an inactive key cannot be. */
watch(() => form.values.active, (active) => {
  if (!active && form.values.isDefault) {
    form.set('isDefault', false);
  }
});

async function close(): Promise<void> {
  if (await form.confirmDiscard()) {
    emit('close');
  }
}

async function submit(): Promise<void> {
  const key = await form.submit();
  if (key !== undefined) {
    emit('saved', key);
  }
}
</script>

<template>
  <UiDialog :open="open" :title="title" :close-label="t('web.dialog.close')" @close="close">
    <form class="key-dialog" novalidate @submit.prevent="submit">
      <UiTextField v-bind="form.bind('name')" :label="t('web.keys.key.name')" required />
      <UiColorField v-bind="form.bind('color')" :label="t('web.keys.key.color')"
        :picker-label="t('web.keys.key.colorPicker')" :hint="t('web.keys.key.colorHint')" />
      <p class="key-dialog__preview">
        <span>{{ t('web.keys.key.preview') }}</span>
        <UiColorMarker :color="form.values.color" :label="previewLabel" />
      </p>
      <UiCheckbox v-bind="form.bind<boolean>('active')" :label="t('web.keys.key.active')" />
      <UiCheckbox v-bind="form.bind<boolean>('isDefault')" :label="t('web.keys.key.isDefault')" />
      <FormStatus :form="form" />
      <FormActions :form="form" @cancel="close" />
    </form>
  </UiDialog>
</template>

<style scoped>
.key-dialog {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}

.key-dialog__preview {
  display: flex;
  align-items: center;
  gap: var(--app-space-3);
  margin: 0;
  color: var(--app-text-muted);
  font-size: 0.875rem;
}
</style>
