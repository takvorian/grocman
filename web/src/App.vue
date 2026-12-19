<script setup lang="ts">
import NoticeArea from '@/app/errors/NoticeArea.vue';
import { useDocumentTitle } from '@/app/navigation/documentTitle';
import { useStartupStore } from '@/app/stores/startup';
import StartupFailureView from '@/app/views/StartupFailureView.vue';

/**
 * The application: the router decides between sign-in, password change and the shell; when the server cannot be
 * reached at start, the startup failure is shown instead (F1). Messages of the whole application on every page (H6).
 */
const startup = useStartupStore();
useDocumentTitle();
</script>

<template>
  <StartupFailureView v-if="startup.failed" />
  <RouterView v-else />
  <NoticeArea />
</template>
