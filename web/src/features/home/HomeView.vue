<script setup lang="ts">
import { computed } from 'vue';
import { useSessionStore } from '@/app/stores/session';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';

const { t } = useText();
const format = useFormat();
const session = useSessionStore();
const displayName = computed(() => session.user?.displayName ?? '');
/** L4: today in the installation's time zone, not the browser's. */
const today = computed(() => format.date(format.today()));
</script>

<template>
  <section class="home">
    <h1>{{ t('web.home.title') }}</h1>
    <p>{{ t('web.home.welcome', [displayName]) }}</p>
    <p class="home__today">{{ t('web.home.today', [today]) }}</p>
  </section>
</template>

<style scoped>
.home {
  max-width: 40rem;
}

.home__today {
  color: var(--app-text-muted);
}
</style>
