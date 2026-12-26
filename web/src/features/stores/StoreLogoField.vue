<script setup lang="ts">
import { computed, useId } from 'vue';
import { textKey, useText } from '@/shared/i18n';
import { usePictureUpload, type RecordPanelState } from '@/shared/record';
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
const headingId = useId();
const label = computed(() => (props.store.logoFileId === undefined ? t('web.stores.logo.choose')
  : t('web.stores.logo.replace')));

const upload = usePictureUpload<Store>({
  panel: props.panel,
  maxBytes: LOGO_MAX_BYTES,
  tooLarge: textKey('web.stores.logo.tooLarge'),
  upload: uploadLogo,
  remove: removeLogo,
  question: { title: textKey('web.stores.logo.removeTitle'), message: textKey('web.stores.logo.removeMessage'),
    confirm: textKey('web.stores.logo.remove') },
});
</script>

<template>
  <div class="logo-field" role="group" :aria-labelledby="headingId" tabindex="-1" data-focus-home>
    <h3 :id="headingId" class="logo-field__heading">{{ t('web.stores.logo.title') }}</h3>
    <div class="logo-field__row">
      <StoreLogo :store="store" size="large" :alt="t('web.stores.logo.alt', [store.name])" />
      <div v-if="canWrite" class="logo-field__controls">
        <UiFileField id="store-logo-file" :model-value="upload.file.value" :label="label" :accept="LOGO_ACCEPT"
          :hint="t('web.stores.logo.hint', [String(LOGO_MAX_MEBIBYTES)])" :disabled="panel.busy.value"
          :errors="upload.errors.value" @update:model-value="upload.choose" />
        <span class="logo-field__status" role="status">{{ upload.uploading.value ? t('web.stores.logo.uploading') : '' }}</span>
        <UiButton v-if="store.logoFileId !== undefined" variant="secondary" icon="delete"
          :label="t('web.stores.logo.remove')" :busy="upload.removing.value" :disabled="panel.busy.value"
          @click="upload.remove(store.name)" />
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
