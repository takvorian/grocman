<script setup lang="ts">
import { useI18n } from 'vue-i18n';
import { ShellRoute } from '@/app/router/names';

const { t } = useI18n();
</script>

<template>
  <section class="status-page">
    <h1>{{ t('web.notFound.title') }}</h1>
    <p>{{ t('web.notFound.text') }}</p>
    <RouterLink :to="{ name: ShellRoute.HOME }">{{ t('web.notFound.home') }}</RouterLink>
  </section>
</template>
