<script setup lang="ts">
import { computed, onMounted, shallowRef } from 'vue';
import { api, call, type SystemInfoResponse } from '@/api';
import { useFormat } from '@/shared/format';
import { textKey, useText, type TextKey } from '@/shared/i18n';
import { UiButton, UiMessage, UiPageHeader } from '@/shared/ui';
import { systemInfoLines } from './systemInfo';

/**
 * W23.1 "System", FM-SET: version, database, server time and time zone of the installation (`GET /system/info`),
 * read-only, with the note on backups and "copy as text" for a support request. The information holds no secret
 * (no addresses, user names or keys); the copy adds only the browser.
 */
const { t } = useText();
const format = useFormat();
const info = shallowRef<SystemInfoResponse | undefined>();
const copyResult = shallowRef<{ tone: 'info' | 'error'; key: TextKey } | undefined>();

const lines = computed(() => (info.value === undefined ? [] : systemInfoLines(info.value, t, format)));

async function copy(): Promise<void> {
  const text = [t('web.settings.system.copyHeading'), ...lines.value.map((line) => `${line.label}: ${line.value}`),
    `${t('web.settings.system.browser')}: ${navigator.userAgent}`].join('\n');
  try {
    await navigator.clipboard.writeText(text);
    copyResult.value = { tone: 'info', key: textKey('web.settings.system.copied') };
  } catch {
    copyResult.value = { tone: 'error', key: textKey('web.settings.system.copyFailed') };
  }
}

onMounted(async () => {
  info.value = await call(api.getSystemInfo());
});
</script>

<template>
  <UiPageHeader :title="t('web.settings.system.title')">
    <template #actions>
      <UiButton variant="secondary" :label="t('web.settings.system.copy')" :disabled="info === undefined"
        @click="copy" />
    </template>
  </UiPageHeader>
  <p v-if="info === undefined" role="status">{{ t('web.settings.loading') }}</p>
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
    <section class="system-info__backup" aria-labelledby="system-backup">
      <h2 id="system-backup">{{ t('web.settings.system.backupTitle') }}</h2>
      <p>{{ t('web.settings.system.backupText') }}</p>
    </section>
  </template>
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

.system-info__backup {
  max-width: 48rem;
}

.system-info__backup h2 {
  font-size: 1.125rem;
}
</style>
