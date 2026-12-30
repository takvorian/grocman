<script setup lang="ts">
import { useText } from '@/shared/i18n';
import { UiButton } from '@/shared/ui';

/** W21.1: the record a filter narrows the list to, by its name, with a button that removes it. */
defineProps<{ label: string; name: string; removeId: string }>();
const emit = defineEmits<{ remove: [] }>();
const { t } = useText();
</script>

<template>
  <div class="list-chosen" role="group" :aria-label="label">
    <span class="list-chosen__label" aria-hidden="true">{{ label }}</span>
    <span class="list-chosen__value">
      <span class="list-chosen__name">{{ name }}</span>
      <UiButton :id="removeId" variant="quiet" icon="close" :aria-label="t('web.list.record.remove', [name])"
        :tooltip="t('web.list.record.remove', [name])" @click="emit('remove')" />
    </span>
  </div>
</template>

<style scoped>
.list-chosen {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-1);
}

.list-chosen__label {
  font-size: 0.875rem;
  color: var(--app-text-muted);
}

.list-chosen__value {
  display: flex;
  align-items: center;
  justify-content: space-between;
  min-height: 2.5rem;
  padding-inline-start: var(--app-space-2);
  border: 1px solid var(--app-border-strong);
  border-radius: 6px;
}

.list-chosen__name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
