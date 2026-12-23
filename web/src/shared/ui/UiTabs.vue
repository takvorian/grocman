<script setup lang="ts">
import { computed, useId, useTemplateRef } from 'vue';
import { usePassedAttributes } from './passedAttributes';

/** One tab: `value` is what `modelValue` names, `count` the number of its entries, formatted. */
export interface TabItem {
  value: string;
  label: string;
  count?: string;
}

/**
 * W04.1: the tabs inside a page (D10) with the content of the chosen one as slot; the tabs of the shell, which are links
 * to pages, are `AppSectionTabs`. One tab stop: the arrow keys, Home and End move the focus along the tabs, Enter,
 * the space bar or a click chooses one (its content may load, so moving alone does not). The bar scrolls sideways
 * where it is wider than the page.
 */
defineOptions({ inheritAttrs: false });
const props = defineProps<{ modelValue: string; tabs: readonly TabItem[]; label: string }>();
const emit = defineEmits<{ 'update:modelValue': [value: string] }>();
defineSlots<{ default?: () => unknown }>();
const passed = usePassedAttributes();
const id = useId();
const bar = useTemplateRef<HTMLElement>('bar');
const panelId = `${id}-panel`;
const chosen = computed(() => props.tabs.findIndex(({ value }) => value === props.modelValue));

const tabId = (index: number): string => `${id}-tab-${index}`;

function targetOf(key: string, index: number): number | undefined {
  const count = props.tabs.length;
  switch (key) {
    case 'ArrowRight': return (index + 1) % count;
    case 'ArrowLeft': return (index - 1 + count) % count;
    case 'Home': return 0;
    case 'End': return count - 1;
    default: return undefined;
  }
}

function move(event: KeyboardEvent, index: number): void {
  if (event.altKey || event.ctrlKey || event.metaKey) {
    return; // a shortcut of the browser: Alt+Left is "back"
  }
  const target = targetOf(event.key, index);
  if (target !== undefined) {
    event.preventDefault();
    bar.value?.querySelectorAll<HTMLElement>('[role="tab"]')[target]?.focus();
  }
}
</script>

<template>
  <div v-bind="passed" class="ui-tabs">
    <div ref="bar" class="ui-tabs__bar" role="tablist" :aria-label="label">
      <button v-for="(tab, index) in tabs" :id="tabId(index)" :key="tab.value" type="button" role="tab" class="ui-tabs__tab"
        :aria-selected="index === chosen ? 'true' : 'false'" :aria-controls="index === chosen ? panelId : undefined"
        :tabindex="index === Math.max(chosen, 0) ? 0 : -1" @click="emit('update:modelValue', tab.value)"
        @keydown="move($event, index)">
        {{ tab.count === undefined ? tab.label : `${tab.label} (${tab.count})` }}
      </button>
    </div>
    <div :id="panelId" role="tabpanel" :aria-labelledby="chosen < 0 ? undefined : tabId(chosen)">
      <slot />
    </div>
  </div>
</template>

<style>
.ui-tabs {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
  min-width: 0;
}

.ui-tabs__bar {
  display: flex;
  gap: var(--app-space-1);
  overflow-x: auto;
  border-bottom: 1px solid var(--app-border-strong);
}

.ui-tabs__tab {
  display: inline-flex;
  flex: none;
  align-items: center;
  min-height: 2.5rem;
  padding: var(--app-space-2) var(--app-space-3);
  font: inherit;
  color: var(--app-text);
  white-space: nowrap;
  cursor: pointer;
  background: transparent;
  border: 0;
  border-bottom: 3px solid transparent;
}

.ui-tabs__tab:focus-visible {
  outline: 2px solid var(--app-focus);
  outline-offset: -2px;
}

.ui-tabs__tab[aria-selected='true'] {
  font-weight: 600;
  border-bottom-color: var(--app-selected);
}
</style>
