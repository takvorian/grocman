<script setup lang="ts">
import ConfirmationHost from '@/app/ConfirmationHost.vue';
import NoticeArea from '@/app/errors/NoticeArea.vue';
import { useDocumentTitle } from '@/app/navigation/documentTitle';
import { computed } from 'vue';
import { useRoute } from 'vue-router';
import { useStartupStore } from '@/app/stores/startup';
import StartupFailureView from '@/app/views/StartupFailureView.vue';
import StartupLoadingView from '@/app/views/StartupLoadingView.vue';

/**
 * The application: the router decides between sign-in, password change and the shell; when the server cannot be
 * reached at start, the startup failure is shown instead (F1); until the start is decided, a loading page (N6).
 * Messages of the whole application on every page (H6); questions asked through `confirm()` (W00.7).
 */
const startup = useStartupStore();
const route = useRoute();
/** N6: the first navigation has not ended yet (no route matched, no failure): the start is still being decided. */
const starting = computed(() => !startup.failed && route.matched.length === 0);
useDocumentTitle();
</script>

<template>
  <StartupFailureView v-if="startup.failed" />
  <StartupLoadingView v-else-if="starting" />
  <RouterView v-else />
  <NoticeArea />
  <!-- Loaded with the application: the route guard and sign-out wait for its answer, a failed chunk must not hang them. -->
  <ConfirmationHost />
</template>
