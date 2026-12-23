<script setup lang="ts">
import { computed } from 'vue';
import type { Ref as RecordRef } from '@/api';
import { useText } from '@/shared/i18n';
import { UiColorMarker } from '@/shared/ui';
import { proposedStateNow, useStateLabel } from './offeredStates';
import type { State } from './statesApi';

/**
 * W09.1: the state an action proposes, in its colour, as `states` has it now. A name too long for its place is cut off
 * and stands in the tooltip; that the state is inactive stands beside the name, so it is never cut off.
 */
const props = defineProps<{ state: RecordRef; states: readonly State[] | undefined }>();
const { t } = useText();
const stateLabel = useStateLabel();
const proposed = computed(() => proposedStateNow(props.states, props.state));
</script>

<template>
  <span class="proposed-state" :title="stateLabel(proposed.name, proposed.status)">
    <UiColorMarker :color="proposed.color" :label="proposed.name" /> <span v-if="proposed.status === 'inactive'"
      class="proposed-state__status">{{ t('web.states.action.inactive') }}</span>
  </span>
</template>

<style scoped>
.proposed-state {
  display: flex;
  gap: var(--app-space-1);
  align-items: center;
}

.proposed-state__status {
  flex: none;
}
</style>
