<script setup lang="ts">
import { onMounted, ref, shallowRef } from 'vue';
import type { LanguageDetailsResponse } from '@/api';
import { useLanguageStore } from '@/app/stores/language';
import { useText } from '@/shared/i18n';
import { UiButton, UiMessage, UiPageHeader } from '@/shared/ui';
import ExportDialog from './ExportDialog.vue';
import ImportDialog from './ImportDialog.vue';
import TextsSubNav from './TextsSubNav.vue';
import TextTable from './TextTable.vue';
import { maintainedLanguages } from './textsApi';

/**
 * W25.1–W25.5: the text table with export and import. The languages are loaded first, because the table's columns
 * (one per language) must be known before the remembered column choice is applied. W25.5: after every change the
 * application's own texts are loaded again, so this page already shows the new text; other users see it the next
 * time their texts load (the note says so).
 */
const { t } = useText();
const languageStore = useLanguageStore();
const languages = shallowRef<LanguageDetailsResponse[]>();
const failed = ref(false);
const exporting = ref(false);
const importing = ref(false);
/** The table's exposed reload (after an import). */
const table = ref<{ reload: () => Promise<void> } | null>(null);

async function load(): Promise<void> {
  failed.value = false;
  try {
    languages.value = await maintainedLanguages();
  } catch (error) {
    failed.value = true;
    throw error;
  }
}

onMounted(load);

/** W25.5: the texts of this browser follow at once (the languages did not change). */
async function changed(): Promise<void> {
  await languageStore.refresh({ languages: false });
}

async function imported(): Promise<void> {
  await table.value?.reload();
  await changed();
}
</script>

<template>
  <UiPageHeader :title="t('web.texts.title')">
    <template #actions>
      <UiButton variant="secondary" icon="download" :label="t('web.texts.export')" :disabled="languages === undefined"
        @click="exporting = true" />
      <UiButton variant="secondary" icon="upload" :label="t('web.texts.import')" :disabled="languages === undefined"
        @click="importing = true" />
    </template>
  </UiPageHeader>
  <TextsSubNav />
  <p class="texts-view__note">{{ t('web.texts.effectNote') }}</p>
  <p v-if="languages === undefined && !failed">{{ t('web.texts.loading') }}</p>
  <UiMessage v-else-if="failed">
    <span class="texts-view__failure">
      {{ t('web.texts.loadFailed') }}
      <UiButton variant="secondary" icon="reload" :label="t('web.list.retry')" @click="load" />
    </span>
  </UiMessage>
  <TextTable v-else-if="languages !== undefined" ref="table" :languages="languages" @changed="changed" />
  <ExportDialog v-if="languages !== undefined" :open="exporting" :languages="languages" @close="exporting = false" />
  <ImportDialog v-if="languages !== undefined" :open="importing" :languages="languages" @close="importing = false"
    @imported="imported" />
</template>

<style scoped>
.texts-view__note {
  margin: 0 0 var(--app-space-4);
  color: var(--app-text-muted);
}

.texts-view__failure {
  display: inline-flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--app-space-3);
}
</style>
