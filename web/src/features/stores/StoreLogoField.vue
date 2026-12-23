<script setup lang="ts">
import { computed, nextTick, ref, shallowRef, useId } from 'vue';
import type { ApiError } from '@/api';
import { confirm } from '@/shared/composables/confirmation';
import { serverFieldMessage, TRY_AGAIN, useStoredMessages, type StoredFieldMessage } from '@/shared/form';
import { textKey, useText } from '@/shared/i18n';
import type { FieldChange, RecordPanelState } from '@/shared/record';
import { UiButton, UiFileField } from '@/shared/ui';
import { LOGO_ACCEPT, LOGO_MAX_BYTES, LOGO_MAX_MEBIBYTES } from './limits';
import type { StoreForm } from './storeForm';
import StoreLogo from './StoreLogo.vue';
import { removeLogo, uploadLogo, type Store } from './storesApi';

/**
 * W10.1, FM-L-2: the logo of the chosen store, beside its form: a chosen file is uploaded at once, with a request of
 * its own. What is wrong with the file is said at the field, everything else above it by the panel.
 */
const props = defineProps<{ panel: RecordPanelState<Store, StoreForm>; store: Store; canWrite: boolean }>();
const { t } = useText();
const messages = useStoredMessages();
const headingId = useId();
/** Part of the contract: the field that names a refused file. */
const FILE_FIELD = 'file';
/** The answer to a file that is too large; a proxy before the server may give it, too, without a code. */
const PAYLOAD_TOO_LARGE_STATUS = 413;

const file = ref<File | null>(null);
const uploading = ref(false);
const errors = shallowRef<readonly StoredFieldMessage[]>([]);
const label = computed(() => (props.store.logoFileId === undefined ? t('web.stores.logo.choose')
  : t('web.stores.logo.replace')));

const tooLarge: StoredFieldMessage = { code: 'PAYLOAD_TOO_LARGE', key: textKey('web.stores.logo.tooLarge') };

const field: FieldChange = {
  messagesOf: (error: ApiError, language) => (error.status === PAYLOAD_TOO_LARGE_STATUS ? [tooLarge]
    : error.errorsOf(FILE_FIELD).map((message) => serverFieldMessage(message, language))),
  show(shown) {
    errors.value = shown;
  },
};

async function upload(chosen: File | null): Promise<void> {
  file.value = chosen;
  if (chosen === null) {
    return;
  }
  if (chosen.size > LOGO_MAX_BYTES) { // the server would refuse it, but only after taking all of it
    props.panel.besideMessage.dismiss();
    errors.value = [tooLarge];
    await nextTick(); // the field has to see the file first, or taking it back changes nothing for it
    file.value = null;
    return;
  }
  uploading.value = true;
  try {
    await props.panel.change((store) => uploadLogo(store, chosen), field);
  } finally {
    uploading.value = false;
    file.value = null; // the same file can be chosen again
  }
}

async function remove(): Promise<void> {
  const confirmed = await confirm({ title: textKey('web.stores.logo.removeTitle'),
    message: textKey('web.stores.logo.removeMessage'), args: [props.store.name],
    confirm: textKey('web.stores.logo.remove'), cancel: textKey('web.confirm.cancel'), destructive: true });
  if (confirmed) {
    await props.panel.change(removeLogo, field);
  }
}
</script>

<template>
  <div class="logo-field" role="group" :aria-labelledby="headingId" tabindex="-1" data-focus-home>
    <h3 :id="headingId" class="logo-field__heading">{{ t('web.stores.logo.title') }}</h3>
    <div class="logo-field__row">
      <StoreLogo :store="store" size="large" :alt="t('web.stores.logo.alt', [store.name])" />
      <div v-if="canWrite" class="logo-field__controls">
        <UiFileField id="store-logo-file" :model-value="file" :label="label" :accept="LOGO_ACCEPT"
          :hint="t('web.stores.logo.hint', [String(LOGO_MAX_MEBIBYTES)])" :disabled="panel.busy.value"
          :errors="messages.fieldMessages(errors, TRY_AGAIN)" @update:model-value="upload" />
        <span class="logo-field__status" role="status">{{ uploading ? t('web.stores.logo.uploading') : '' }}</span>
        <UiButton v-if="store.logoFileId !== undefined" variant="secondary" icon="delete"
          :label="t('web.stores.logo.remove')" :disabled="panel.busy.value" @click="remove" />
      </div>
    </div>
  </div>
</template>

<style scoped>
.logo-field {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-2);
  padding-top: var(--app-space-3);
  border-top: 1px solid var(--app-border);
}

.logo-field__heading {
  margin: 0;
  font-size: 1rem;
}

.logo-field__row {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-3) var(--app-space-4);
  align-items: flex-start;
}

.logo-field__controls {
  display: flex;
  flex: 1 1 14rem;
  flex-direction: column;
  gap: var(--app-space-2);
  align-items: flex-start;
  min-width: 0;
}

.logo-field__status:empty {
  display: none;
}
</style>
