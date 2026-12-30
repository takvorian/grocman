<script setup lang="ts">
import { computed } from 'vue';
import type { ImportHintResponse, ImportQuestionResponse } from '@/api';
import { useStoredMessages } from '@/shared/form';
import { useFormat } from '@/shared/format';
import { enumKey, useText } from '@/shared/i18n';
import { pathOf, type Answers, type AskedEntity } from './answers';
import QuestionField, { type SaidOfAnswer } from './QuestionField.vue';
import type { QuestionMessages } from './questionMessages';

/**
 * W26.3: what the source cannot answer. The questions about one record stand side by side in a block named after it, the
 * blocks below the kind of the record, so that forty units are read one by one.
 */
const props = defineProps<{
  answers: Answers;
  hints: readonly ImportHintResponse[];
  /** What the last import from this page said about its answers. */
  messages: QuestionMessages;
  /** The language of the server's texts, where it is not that of the page. */
  textLanguage: string | undefined;
}>();
const { t } = useText();
const format = useFormat();
const stored = useStoredMessages();

const hintsByKey = computed(() => {
  const found = new Map<string, string[]>();
  for (const { questionKey, text } of props.hints) {
    if (questionKey !== undefined) {
      found.set(questionKey, [...found.get(questionKey) ?? [], text]);
    }
  }
  return found;
});
const hintsOf = (key: string): readonly string[] => hintsByKey.value.get(key) ?? [];

/** What the import said about the answer in the field, or about the one it was sent with in its place. */
function saidOf(question: ImportQuestionResponse, index: number): SaidOfAnswer {
  const said = props.messages.at(question, props.answers.answerOf(index).trim() || undefined);
  const messages = stored.fieldMessages(said?.messages ?? []);
  return said === undefined || said.isPresent ? { present: messages, earlier: [], sent: undefined }
    : { present: [], earlier: messages.map(({ message }) => message), sent: said.sent };
}

function openIn({ records }: AskedEntity): number {
  const open = new Set(props.answers.open.value);
  return records.flatMap(({ indexes }) => indexes).filter((index) => open.has(index)).length;
}
</script>

<template>
  <div v-if="answers.asked.value.length > 0" class="import-questions">
    <h3 class="import-questions__title">{{ t('web.import.questions.title') }}</h3>
    <p class="import-questions__note">{{ t('web.import.questions.note') }}</p>
    <section v-for="group in answers.groups.value" :key="group.entity" class="import-questions__group"
      :aria-labelledby="`import-questions-${group.entity}`">
      <h4 :id="`import-questions-${group.entity}`" class="import-questions__entity">
        {{ t(enumKey('ImportEntity', group.entity)) }}
      </h4>
      <p v-if="openIn(group) > 0" class="import-questions__note">
        {{ t('web.import.questions.open', [format.number(openIn(group))]) }}
      </p>
      <fieldset v-for="record in group.records" :key="record.key" class="import-questions__record">
        <legend>{{ record.name || record.key }}</legend>
        <div class="import-questions__fields">
          <template v-for="index in record.indexes" :key="answers.asked.value[index]?.key">
            <QuestionField v-if="answers.asked.value[index] !== undefined" :question="answers.asked.value[index]"
              :binding="answers.form.bind<unknown>(pathOf(index))"
              :is-answered="answers.form.holdsInput(pathOf(index))" :hints="hintsOf(answers.asked.value[index].key)"
              :said="saidOf(answers.asked.value[index], index)" :text-language="textLanguage" />
          </template>
        </div>
      </fieldset>
    </section>
  </div>
</template>

<style scoped>
.import-questions,
.import-questions__group {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
  min-width: 0;
}

.import-questions__title,
.import-questions__entity,
.import-questions__note {
  margin: 0;
}

.import-questions__title {
  font-size: 1.125rem;
}

.import-questions__entity {
  font-size: 1rem;
}

.import-questions__record {
  min-width: 0;
  margin: 0;
  padding: var(--app-space-2) var(--app-space-3) var(--app-space-3);
  background: var(--app-surface);
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
}

.import-questions__record legend {
  padding: 0 var(--app-space-1);
  font-weight: 600;
  overflow-wrap: anywhere;
}

/* One below the other on a phone, up to four beside each other; the inputs of a row stand on one line. */
.import-questions__fields {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(min(13rem, 100%), 1fr));
  gap: var(--app-space-3) var(--app-space-4);
  align-items: start;
}

.import-questions__fields :deep(label) {
  min-height: 2.6em;
  display: flex;
  align-items: flex-end;
}
</style>
