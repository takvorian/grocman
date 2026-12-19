<script setup lang="ts">
import { useText } from '@/shared/i18n';
import { ShellRoute } from '@/app/router/names';

/** Q-SEC-7: a page the user may not open (direct link or bookmark); the navigation never offers it. */
const { t } = useText();
</script>

<template>
  <section class="status-page">
    <h1>{{ t('web.noAccess.title') }}</h1>
    <p>{{ t('web.noAccess.text') }}</p>
    <RouterLink :to="{ name: ShellRoute.HOME }">{{ t('web.noAccess.home') }}</RouterLink>
  </section>
</template>
