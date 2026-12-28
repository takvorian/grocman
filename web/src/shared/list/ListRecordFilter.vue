<script setup lang="ts">
import { computed, nextTick, onScopeDispose, ref, shallowRef, useTemplateRef, watch } from 'vue';
import { useReading } from '@/shared/composables/useReading';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { LAYER, UiButton, UiTextField, usePopupClosing, type ChoiceOption } from '@/shared/ui';
import { TEXT_FILTER_MAX_LENGTH, type RecordFilter } from './filters';
import { SEARCH_DELAY_MS } from './useListView';

/**
 * W21.1: the control of a `recordFilter`: a search field whose hits unfold below it (Arrow down leads to them, Escape
 * closes them, Enter takes the only one), and in its place the name of the chosen record with a button that removes it. The
 * focus stays with the control when the one takes the place of the other (Q-UX-1).
 */
const props = defineProps<{ id: string; filter: RecordFilter; modelValue: string }>();
const emit = defineEmits<{ 'update:modelValue': [id: string] }>();
const { t } = useText();
const format = useFormat();
const root = useTemplateRef<HTMLElement>('root');
const typed = ref('');
const isOpen = ref(false);
/** The record chosen here: its name is known. */
const chosen = shallowRef<ChoiceOption>();

const found = useReading((signal) => props.filter.search(typed.value.trim(), signal));
const named = useReading(async (signal) => ({ value: props.modelValue,
  label: await props.filter.nameOf(props.modelValue, signal) }));
const name = computed(() => [chosen.value, named.value.value].find((record) => record?.value === props.modelValue)?.label
  ?? t('web.list.record.unnamed', [props.modelValue]));
const hits = computed(() => (found.loading.value || found.failed.value ? [] : found.value.value?.records ?? []));
const listId = computed(() => `${props.id}-hits`);
const isExpanded = computed(() => isOpen.value && hits.value.length > 0);
const further = computed(() => (found.value.value === undefined ? 0
  : found.value.value.total - found.value.value.records.length));

let timer: ReturnType<typeof setTimeout> | undefined;
onScopeDispose(() => clearTimeout(timer));

/** The text the hits are for; Enter right after typing asks at once. */
const asked = ref('');
async function search(): Promise<void> {
  clearTimeout(timer);
  asked.value = typed.value.trim();
  isOpen.value = asked.value !== '';
  if (isOpen.value) {
    await found.load();
  }
}

watch(typed, () => {
  clearTimeout(timer);
  timer = setTimeout(() => {
    if (root.value?.contains(document.activeElement) === true) { // nothing unfolds behind who has gone on
      void search();
    }
  }, SEARCH_DELAY_MS);
});

watch(() => props.modelValue, (id) => {
  if (id !== '' && chosen.value?.value !== id) {
    void named.load();
  }
}, { immediate: true });

const focusOn = async (id: string): Promise<void> => {
  await nextTick();
  document.getElementById(id)?.focus();
};
/** Q-UX-1: "try again" goes with the message; the hits are found from the field. */
function retry(): void {
  document.getElementById(props.id)?.focus();
  void found.load();
}

const removeId = computed(() => `${props.id}-remove`);

function choose(record: ChoiceOption): void {
  chosen.value = record;
  typed.value = '';
  isOpen.value = false;
  emit('update:modelValue', record.value);
  void focusOn(removeId.value);
}

function remove(): void {
  emit('update:modelValue', '');
  void focusOn(props.id);
}

async function entered(event: KeyboardEvent): Promise<void> {
  event.preventDefault();
  if (typed.value.trim() !== asked.value || !isOpen.value) {
    await search();
  }
  const [only, ...others] = found.value.value?.records ?? [];
  if (only !== undefined && others.length === 0 && !found.loading.value && isOpen.value) {
    choose(only);
  }
}

/** Arrow keys walk through the field and the hits. */
function walk(event: KeyboardEvent, step: number): void {
  const stops = [...root.value?.querySelectorAll<HTMLElement>('input, [data-hit]') ?? []];
  const next = stops[stops.indexOf(document.activeElement as HTMLElement) + step];
  if (isOpen.value && next !== undefined) {
    event.preventDefault();
    next.focus();
  }
}

const closing = usePopupClosing({
  root,
  isOpen: () => isOpen.value,
  close: () => {
    isOpen.value = false;
  },
  opener: () => document.getElementById(props.id),
});
</script>

<template>
  <div ref="root" class="list-record" @focusout="closing.onFocusout" @keydown="closing.onKeydown"
    @keydown.down="walk($event, 1)" @keydown.up="walk($event, -1)">
    <div v-if="modelValue !== ''" class="list-record__chosen" role="group" :aria-label="t(filter.label)">
      <span class="list-record__label" aria-hidden="true">{{ t(filter.label) }}</span>
      <span class="list-record__value">
        <span class="list-record__name">{{ name }}</span>
        <UiButton :id="removeId" variant="quiet" icon="close" :aria-label="t('web.list.record.remove', [name])"
          :tooltip="t('web.list.record.remove', [name])" @click="remove" />
      </span>
    </div>
    <template v-else>
      <div @keydown.enter="entered">
        <UiTextField :id="id" v-model="typed" type="search" role="combobox" :aria-expanded="isExpanded ? 'true' : 'false'"
          :aria-controls="isExpanded ? listId : undefined" :label="t(filter.label)" autocomplete="off"
          autocapitalize="off" :spellcheck="false" :maxlength="TEXT_FILTER_MAX_LENGTH" />
      </div>
      <div v-if="isOpen" class="list-record__hits"
        :style="{ zIndex: LAYER.popups }">
        <span v-if="found.loading.value" role="status">{{ t('web.list.loading') }}</span>
        <template v-else-if="found.failed.value">
          <span role="alert">{{ t('web.list.record.failed') }}</span>
          <UiButton variant="secondary" icon="reload" :label="t('web.list.retry')" @click="retry" />
        </template>
        <template v-else-if="found.value.value !== undefined">
          <span v-if="hits.length === 0" role="status">{{ t('web.list.record.none', [asked]) }}</span>
          <div v-else :id="listId" class="list-record__list" role="listbox" :aria-label="t('web.list.record.found')">
            <button v-for="record in hits" :key="record.value" type="button" role="option" aria-selected="false" data-hit
              class="list-record__hit" @click="choose(record)">{{ record.label }}</button>
          </div>
          <span v-if="further > 0" class="list-record__label">
            {{ t('web.list.record.further', [format.number(further)]) }}
          </span>
        </template>
      </div>
    </template>
  </div>
</template>

<style scoped>
.list-record {
  position: relative;
}

.list-record__chosen {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-1);
}

.list-record__label {
  font-size: 0.875rem;
  color: var(--app-text-muted);
}

.list-record__value {
  display: flex;
  align-items: center;
  justify-content: space-between;
  min-height: 2.5rem;
  padding-inline-start: var(--app-space-2);
  border: 1px solid var(--app-border-strong);
  border-radius: 6px;
}

.list-record__name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.list-record__list {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-1);
}

.list-record__hits {
  position: absolute;
  display: flex;
  flex-direction: column;
  align-items: stretch;
  gap: var(--app-space-1);
  width: max(100%, 16rem);
  max-height: 20rem;
  overflow-y: auto;
  margin-top: var(--app-space-1);
  padding: var(--app-space-2);
  background: var(--app-surface);
  border: 1px solid var(--app-border-strong);
  border-radius: 6px;
  box-shadow: 0 8px 24px rgb(0 0 0 / 18%);
}

.list-record__hit {
  min-height: 2.5rem;
  padding: var(--app-space-1) var(--app-space-2);
  font: inherit;
  text-align: start;
  overflow-wrap: anywhere;
  color: inherit;
  background: none;
  border: 0;
  border-radius: 4px;
  cursor: pointer;
}

.list-record__hit:is(:hover, :focus-visible) {
  background: var(--app-background);
}
</style>
