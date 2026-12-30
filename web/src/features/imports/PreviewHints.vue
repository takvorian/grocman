<script setup lang="ts">
import { computed } from 'vue';
import type { ImportHintResponse } from '@/api';
import { useFormat } from '@/shared/format';
import { enumKey, useText } from '@/shared/i18n';
import { UiMessage } from '@/shared/ui';
import { groupHints, type HintGroup } from './hintGroups';

/**
 * W26.3: what is to be known before the import. A hint about the whole of it is a message of its own; the others lie in
 * groups that unfold. A short group of warnings is open at once, notes and long groups are closed.
 */
const props = defineProps<{
  hints: readonly ImportHintResponse[];
  /** How many hints the server left out. */
  omitted: number;
  /** The language of the texts, where it is not that of the page. */
  textLanguage: string | undefined;
}>();
const { t } = useText();
const format = useFormat();
/** More lines would push the questions out of view. */
const OPEN_LINES = 10;
const general = computed(() => props.hints.filter(({ entity }) => entity === undefined));
const groups = computed(() => groupHints(props.hints));
const isOpen = ({ level, lines }: HintGroup): boolean => level !== 'INFO' && lines.length <= OPEN_LINES;
</script>

<template>
  <div v-if="hints.length > 0" class="preview-hints">
    <h3 class="preview-hints__title">{{ t('web.import.hints.title') }}</h3>
    <UiMessage v-for="(hint, index) in general" :key="index" :tone="hint.level === 'INFO' ? 'info' : 'error'"
      politeness="polite">
      {{ t(enumKey('ImportMessageLevel', hint.level)) }}: <span :lang="textLanguage">{{ hint.text }}</span>
    </UiMessage>
    <details v-for="group in groups" :key="group.key" :open="isOpen(group)">
      <summary>
        {{ t('web.import.hints.group', [t(enumKey('ImportMessageLevel', group.level)),
          t(enumKey('ImportEntity', group.entity)), format.number(group.count)]) }}
      </summary>
      <ul>
        <li v-for="line in group.lines" :key="line.text">
          <span :lang="textLanguage">{{ line.text }}</span>
          <template v-if="line.records.length > 0"> – <bdi>{{ line.records.join(', ') }}</bdi></template>
        </li>
      </ul>
    </details>
    <p v-if="omitted > 0" class="preview-hints__omitted">
      {{ t('web.import.hints.omitted', [format.number(omitted)]) }}
    </p>
  </div>
</template>

<style scoped>
.preview-hints {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
  max-width: 56rem;
  overflow-wrap: anywhere;
}

.preview-hints__title {
  margin: 0;
  font-size: 1.125rem;
}

.preview-hints__omitted {
  margin: 0;
}

.preview-hints summary {
  font-weight: 600;
  cursor: pointer;
}

.preview-hints ul {
  margin: var(--app-space-2) 0 0;
  padding-left: var(--app-space-5);
}
</style>
