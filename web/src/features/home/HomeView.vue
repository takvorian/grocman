<script setup lang="ts">
import { computed } from 'vue';
import { useI18n } from 'vue-i18n';
import { useSessionStore } from '@/app/stores/session';
import { useFormat } from '@/shared/format';

const { t } = useI18n();
const format = useFormat();
const session = useSessionStore();
const today = new Date();
const displayName = computed(() => session.user?.displayName ?? '');
</script>

<template>
  <section class="home">
    <h1>{{ t('web.home.title') }}</h1>
    <p>{{ t('web.home.welcome', [displayName]) }}</p>
    <p class="home__today">{{ t('web.home.today', [format.date(today)]) }}</p>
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
