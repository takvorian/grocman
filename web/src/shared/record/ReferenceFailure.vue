<script setup lang="ts">
import { nextTick, useTemplateRef, watch } from 'vue';
import { useText } from '@/shared/i18n';
import { UiButton } from '@/shared/ui';
import type { ReferenceList } from './referenceList';

/** W00.7: says that the choices of a form could not be loaded (`useReferenceList`), with "try again". */
const props = defineProps<{
  list: Pick<ReferenceList<unknown>, 'failed' | 'loading' | 'load'>;
  text: string;
  /** The id of the field that takes the focus from "try again" once the choices are there. */
  nextField: string;
}>();
const { t } = useText();
const failure = useTemplateRef<HTMLElement>('failure');

/** Runs before the message goes from the page, while its button still has the focus. */
watch(() => props.list.failed.value, async (failed) => {
  if (!failed && failure.value?.contains(document.activeElement) === true) {
    await nextTick();
    document.getElementById(props.nextField)?.focus();
  }
});
</script>

<template>
  <div v-if="list.failed.value" ref="failure" class="reference-failure">
    <span v-if="!list.loading.value" role="alert">{{ text }}</span>
    <UiButton variant="secondary" icon="reload" :label="t('web.record.failed.retry')" @click="list.load()" />
  </div>
</template>

<style scoped>
.reference-failure {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--app-space-3);
}
</style>
