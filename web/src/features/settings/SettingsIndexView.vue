<script setup lang="ts">
import { computed } from 'vue';
import { useRouter } from 'vue-router';
import { SETTINGS_SECTION, visibleTabs } from '@/app/navigation/sectionTabs';
import { useSessionStore } from '@/app/stores/session';
import NoAccessView from '@/app/views/NoAccessView.vue';

/**
 * W23.1: the navigation entry "Settings" opens the first tab the user may open (in the order of the tab table); a
 * user who may open none (e.g. only USER_ADMIN while no feature has the users tab) gets "no access".
 */
const router = useRouter();
const session = useSessionStore();
const first = computed(() => visibleTabs(SETTINGS_SECTION, (name) => router.hasRoute(name),
  (permissions) => session.holdsAny(permissions))[0]);
if (first.value !== undefined) {
  void router.replace({ name: first.value.route });
}
</script>

<template>
  <NoAccessView v-if="first === undefined" />
</template>
