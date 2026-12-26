<script setup lang="ts">
import { ref } from 'vue';
import { useRouter } from 'vue-router';
import { useStartupStore } from '@/app/stores/startup';
import { keepingFocus } from '@/shared/composables/focusReturn';
import { useText } from '@/shared/i18n';
import { AppLogo, UiButton } from '@/shared/ui';
import BarePage from './BarePage.vue';

/**
 * F1: the server cannot be reached (or did not answer as expected) at start. Shown with the built-in texts when no
 * text of the server is available; "try again" opens the requested page again.
 */
const { t } = useText();
const router = useRouter();
const startup = useStartupStore();
const busy = ref(false);

async function retry(): Promise<void> {
  busy.value = true;
  try {
    await keepingFocus(() => startup.retry(router)); // to the heading of the page that takes the place of this one
  } finally {
    busy.value = false;
  }
}
</script>

<template>
  <BarePage title-id="startup-title">
    <AppLogo :size="48" />
    <h1 id="startup-title">{{ t('web.login.system.unreachable') }}</h1>
    <p>{{ t('web.login.system.unreachableHint') }}</p>
    <UiButton :label="t('web.login.system.retry')" :busy="busy" full-width @click="retry" />
  </BarePage>
</template>
