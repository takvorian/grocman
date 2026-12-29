<script setup lang="ts" generic="Row, F extends FilterDefinitions, S extends string">
import { computed, nextTick, ref, useId, watch } from 'vue';
import { keepingFocus } from '@/shared/composables/focusReturn';
import { useStoredMessages, type StoredFieldMessage } from '@/shared/form';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { UiButton } from '@/shared/ui';
import type { FilterDefinitions } from '../filters';
import { inputText } from './cellText';
import type { GridColumn } from './columns';
import type { EditableTable } from './editableTable';
import { useLostInputText } from './lostInput';
import type { RowState } from './edits';

/**
 * W06.4: every cell that keeps the changes from being saved, also in rows and columns that are not on the page; each
 * entry leads to its cell. A value someone else has changed can be taken over here, and the changes of a row that no
 * longer exists can be dropped. Input that such a value rules out is named until it is dismissed. The slot says what happened; `headingId` takes the focus.
 */
const props = defineProps<{ grid: EditableTable<Row, F, S>; headingId: string }>();
defineSlots<{ default: () => unknown }>();
const { t } = useText();
const format = useFormat();
const messages = useStoredMessages();
const lostText = useLostInputText(() => props.grid);
const id = useId();
/** More are not read one by one; correcting some brings up the next, and all are shown on request. */
const SHOWN = 50;
const showsAll = ref(false);

interface Problem {
  key: string;
  text: string;
  state: RowState<Row>;
  row: number;
  /** Absent: the whole row. */
  column?: GridColumn<Row, S> | undefined;
  /** Someone else's value can be taken; not where another cell of the user's rules it out. */
  takeable?: boolean;
  /** Input that is ruled out: named, not sent. */
  lost?: boolean;
}

function errorText(errors: readonly StoredFieldMessage[]): string {
  return messages.fieldMessages(errors).map(({ message }) => message).join(' ');
}

function problemsOf(state: RowState<Row>): Problem[] {
  const row = props.grid.keyOf(state.row);
  const name = props.grid.nameOf(state.row);
  if (state.gone) {
    return [{ key: String(row), row, state, text: t(props.grid.goneTexts.problem, [name]) }];
  }
  return props.grid.allColumns.flatMap((column): Problem[] => {
    const errors = state.errors.get(column.key);
    const conflict = state.conflicts.has(column.key);
    const block = state.blocks.get(column.key);
    const theirs = inputText(column, column.read(state.row), props.grid.language.value, state.row);
    const lost = state.lost.has(column.key);
    const reasons = [
      ...lostText(state, column),
      ...(errors === undefined ? [] : [errorText(errors)]),
      ...((conflict || lost) && block !== undefined ? [t(block.reason)] : []),
      ...(conflict ? [state.doubts.has(column.key) ? t('web.grid.unsure', [theirs || t('web.grid.empty')])
        : t('web.grid.conflict', [theirs || t('web.grid.empty')])] : []),
    ];
    return reasons.length === 0 ? [] : [{ key: `${row}-${column.key}`, row, state, column,
      takeable: conflict && block === undefined, lost,
      text: t('web.grid.problem.cell', [name, t(column.label), reasons.join(' ')]) }];
  });
}

const problems = computed(() => props.grid.edits.withInput.value.flatMap(problemsOf));

/**
 * The panel keeps its height while its entries are solved: leaving a cell solves one, and what the mouse was pressed
 * on below would otherwise move away before the button is released.
 */
const panel = ref<HTMLElement | null>(null);
const height = ref(0);
watch(problems, () => {
  height.value = panel.value?.offsetHeight ?? 0;
}, { flush: 'pre' });

function open({ row, column }: Problem): void {
  void props.grid.goTo({ row, column: (column ?? props.grid.allColumns[0])?.key ?? '' });
}

/** The entry goes with its button: the focus stays in the list, or in the table when the panel goes with its last one. */
function solving(change: () => void): Promise<void> {
  return keepingFocus(async () => {
    change();
    await nextTick();
  }, () => (document.getElementById(props.headingId) === null ? undefined : props.headingId));
}

function takeTheirs({ state, column }: Problem): Promise<void> {
  return solving(() => {
    if (column !== undefined) {
      props.grid.edits.set([{ row: state.row, column: column.key, value: column.read(state.row) }]);
    }
  });
}

function dismiss({ row, column }: Problem): Promise<void> {
  return solving(() => props.grid.edits.dismiss({ row, column: column?.key ?? '' }));
}

function drop({ row }: Problem): Promise<void> {
  return solving(() => props.grid.edits.drop(row));
}
</script>

<template>
  <section ref="panel" class="grid-problems" :style="{ minHeight: `${height}px` }" :aria-labelledby="headingId">
    <div :id="headingId" class="grid-problems__heading" tabindex="-1"><slot /></div>
    <p v-if="problems.length > 0" :id="`${id}-count`" class="grid-problems__count">
      {{ t('web.grid.problem.count', [format.number(problems.length)]) }}
      <template v-if="problems.length > SHOWN">
        <template v-if="!showsAll">{{ t('web.grid.problem.more', [format.number(problems.length - SHOWN)]) }}</template>
        <UiButton variant="quiet" :label="showsAll ? t('web.grid.problem.showFewer') : t('web.grid.problem.showAll')"
          @click="showsAll = !showsAll" />
      </template>
    </p>
    <ul v-if="problems.length > 0" class="grid-problems__list" :aria-labelledby="`${id}-count`">
      <li v-for="problem in showsAll ? problems : problems.slice(0, SHOWN)" :key="problem.key">
        <button type="button" class="grid-problems__link" @click="open(problem)">{{ problem.text }}</button>
        <UiButton v-if="problem.takeable" variant="quiet" :label="t('web.grid.problem.take')"
          :aria-label="t('web.grid.problem.takeAt', [grid.nameOf(problem.state.row), problem.column === undefined ? '' : t(problem.column.label)])"
          @click="takeTheirs(problem)" />
        <UiButton v-if="problem.lost" variant="quiet" :label="t('web.grid.problem.dismiss')"
          :aria-label="t('web.grid.problem.dismissAt', [grid.nameOf(problem.state.row), problem.column === undefined ? '' : t(problem.column.label)])"
          @click="dismiss(problem)" />
        <UiButton v-if="problem.state.gone" variant="quiet" :label="t('web.grid.problem.drop')"
          @click="drop(problem)" />
      </li>
    </ul>
  </section>
</template>

<style scoped>
.grid-problems {
  box-sizing: border-box;
  padding: var(--app-space-3) var(--app-space-4);
  background: var(--app-surface);
  border: 2px solid var(--app-error);
  border-radius: var(--app-radius);
}

.grid-problems__heading {
  font-weight: 650;
}

.grid-problems__count {
  margin: var(--app-space-2) 0 0;
}

.grid-problems__list {
  max-height: 14rem;
  padding-inline-start: var(--app-space-4);
  margin: 0;
  overflow-y: auto;
}

.grid-problems__link {
  padding: var(--app-space-1) 0;
  font: inherit;
  color: var(--app-link);
  text-align: start;
  text-decoration: underline;
  background: none;
  border: 0;
  cursor: pointer;
}
</style>
