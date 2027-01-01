<script setup lang="ts">
import { computed, nextTick, onMounted, shallowRef } from 'vue';
import { api, call, isApiError, type SystemInfoResponse } from '@/api';
import { useFormat } from '@/shared/format';
import { textKey, useText, type TextKey } from '@/shared/i18n';
import { UiButton, UiMessage, UiPageHeader, UiTextArea } from '@/shared/ui';
import { systemInfoLines, systemInfoText } from './systemInfo';

/**
 * W23.1 "System", FM-SET: version, database, server time and time zone of the installation (`GET /system/info`),
 * read-only, with the note on backups and "copy as text" for a support request. The information holds no secret
 * (no addresses, user names or keys); the copy adds only the browser. Where the browser offers no clipboard (plain
 * http to an address in the home network, the usual case) or refuses it, the text is shown to be copied by hand.
 * FM-IMP-5: the logs of the imports are a list of their own, linked from here.
 */
const { t } = useText();
const format = useFormat();
const info = shallowRef<SystemInfoResponse | undefined>();
const state = shallowRef<'loading' | 'failed' | 'loaded'>('loading');
const copyResult = shallowRef<{ tone: 'info' | 'error'; key: TextKey } | undefined>();
const manualCopy = shallowRef(false);

const MANUAL_COPY_ID = 'system-info-text';
const lines = computed(() => (info.value === undefined ? [] : systemInfoLines(info.value, t, format)));
const text = computed(() => systemInfoText(lines.value, t, navigator.userAgent));

async function load(): Promise<void> {
  state.value = 'loading';
  try {
    info.value = await call(api.getSystemInfo());
    state.value = 'loaded';
  } catch (error) {
    if (!isApiError(error)) {
      throw error;
    }
    state.value = 'failed';
  }
}

async function showForManualCopy(): Promise<void> {
  manualCopy.value = true;
  await nextTick();
  const field = document.getElementById(MANUAL_COPY_ID);
  if (field instanceof HTMLTextAreaElement) {
    field.focus();
    field.select();
  }
}

async function copy(): Promise<void> {
  // `navigator.clipboard` exists only in a secure context (https or localhost)
  const clipboard = navigator.clipboard as Clipboard | undefined;
  try {
    if (clipboard === undefined) {
      throw new DOMException('No clipboard', 'NotAllowedError');
    }
    await clipboard.writeText(text.value);
    copyResult.value = { tone: 'info', key: textKey('web.settings.system.copied') };
  } catch {
    copyResult.value = { tone: 'error', key: textKey('web.settings.system.copyFailed') };
    await showForManualCopy();
  }
}

onMounted(load);
</script>

<template>
  <UiPageHeader :title="t('web.settings.system.title')">
    <template #actions>
      <UiButton variant="secondary" :label="t('web.settings.system.copy')" :disabled="state !== 'loaded'"
        @click="copy" />
    </template>
  </UiPageHeader>
  <p v-if="state === 'loading'" role="status">{{ t('web.settings.system.loading') }}</p>
  <div v-else-if="state === 'failed'" class="system-info__failed">
    <UiMessage tone="error">{{ t('web.settings.system.loadFailed') }}</UiMessage>
    <UiButton variant="secondary" icon="reload" :label="t('web.settings.system.retry')" @click="load" />
  </div>
  <template v-else>
    <dl class="system-info">
      <template v-for="line in lines" :key="line.label">
        <dt>{{ line.label }}</dt>
        <dd>{{ line.value }}</dd>
      </template>
    </dl>
    <div aria-live="polite">
      <UiMessage v-if="copyResult !== undefined" :tone="copyResult.tone" :dismiss-label="t('web.settings.dismiss')"
        @dismiss="copyResult = undefined">
        {{ t(copyResult.key) }}
      </UiMessage>
    </div>
    <div v-if="manualCopy" class="system-info__manual">
      <UiTextArea :id="MANUAL_COPY_ID" :model-value="text" readonly :rows="lines.length + 2"
        :label="t('web.settings.system.manualCopy')" />
    </div>
    <section class="system-info__backup" aria-labelledby="system-backup">
      <h2 id="system-backup">{{ t('web.settings.system.backupTitle') }}</h2>
      <p>{{ t('web.settings.system.backupText') }}</p>
    </section>
  </template>
  <section class="system-info__backup" aria-labelledby="system-imports">
    <h2 id="system-imports">{{ t('web.settings.system.importsTitle') }}</h2>
    <p>{{ t('web.settings.system.importsText') }}</p>
    <RouterLink :to="{ name: 'settingsSystemImports' }">{{ t('web.settings.system.importsLink') }}</RouterLink>
  </section>
</template>

<style scoped>
.system-info {
  display: grid;
  grid-template-columns: max-content minmax(0, 1fr);
  gap: var(--app-space-2) var(--app-space-4);
  max-width: 48rem;
  margin: 0 0 var(--app-space-4);
  padding: var(--app-space-4);
  background: var(--app-surface);
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
}

.system-info dt {
  color: var(--app-text-muted);
}

.system-info dd {
  margin: 0;
  overflow-wrap: anywhere;
}

.system-info__failed {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: var(--app-space-3);
  max-width: 48rem;
}

.system-info__manual,
.system-info__backup {
  max-width: 48rem;
}

.system-info__manual {
  margin-top: var(--app-space-3);
}

.system-info__backup h2 {
  font-size: 1.125rem;
}
</style>
