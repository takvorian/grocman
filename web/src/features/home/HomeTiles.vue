<script setup lang="ts">
import type { Reading } from '@/shared/composables/useReading';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { ReferenceFailure } from '@/shared/record';
import { UiIcon } from '@/shared/ui';
import type { HomeTile } from './homeTiles';

/** W02.1: the numbers of the start page, each a link to what it counts. */
defineProps<{ reading: Reading<HomeTile[]> }>();
const TILES_ID = 'home-tiles';
const { t } = useText();
const format = useFormat();
</script>

<template>
  <nav :id="TILES_ID" class="home-tiles" tabindex="-1" :aria-label="t('web.home.tiles')">
    <ReferenceFailure :list="reading" :text="t('web.home.tilesFailed')" :next-field="TILES_ID" />
    <ul v-if="reading.value.value !== undefined">
      <li v-for="tile in reading.value.value" :key="tile.key">
        <RouterLink class="home-tiles__tile" :class="{ 'home-tiles__tile--urgent': tile.urgent && tile.count > 0 }" :to="tile.to">
          <UiIcon :name="tile.icon" />
          <span class="home-tiles__count">{{ format.number(tile.count) }}</span>
          {{ ' ' }}<span>{{ t(tile.label) }}</span>
        </RouterLink>
      </li>
    </ul>
  </nav>
</template>

<style scoped>
.home-tiles ul {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(10rem, 1fr));
  gap: var(--app-space-3);
  margin: 0;
  padding: 0;
  list-style: none;
}

.home-tiles__tile {
  display: grid;
  grid-template-columns: auto 1fr;
  align-items: center;
  gap: 0 var(--app-space-2);
  height: 100%;
  padding: var(--app-space-3) var(--app-space-4);
  color: var(--app-text);
  text-decoration: none;
  background: var(--app-surface);
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
}

.home-tiles__tile:hover {
  border-color: var(--app-selected);
}

.home-tiles__tile > :last-child {
  grid-column: 1 / -1;
  color: var(--app-text-muted);
}

.home-tiles__count {
  font-size: 1.5rem;
  font-weight: 700;
  line-height: 1.25;
}

.home-tiles__tile--urgent {
  border-color: var(--app-error);
}

.home-tiles__tile--urgent .home-tiles__count {
  color: var(--app-error);
}
</style>
