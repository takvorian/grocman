<script setup lang="ts">
import { usePassedAttributes } from './passedAttributes';
import { computed, defineAsyncComponent, ref, watch } from 'vue';
import Button from 'openvue/button';
import type MenuComponent from 'openvue/menu';
import type { MenuItem } from 'openvue/menuitem';
import type { IconName } from './icons';
import type { MenuAction, MenuEntry } from './menu';
import UiIcon from './UiIcon.vue';

/**
 * A button that opens a menu (D10): arrow keys move in the menu, Escape and choosing an entry close it and return the
 * focus to the button. `label` is the button's accessible name; the default slot is its visible content. `disabled`
 * blocks the menu visibly while its actions cannot run (a save of the same records is under way). A click before the
 * menu's module has arrived opens the menu as soon as it is there, unless the user has moved on by then; a second
 * click takes it back.
 *
 * Q-UX-1: the menu draws a heading and its entries as one flat list. The heading is therefore the group (WAI-ARIA): it is
 * named like its text, which is not read twice, and owns the entries below it.
 */
const props = defineProps<{ id: string; label: string; entries: readonly MenuEntry[]; disabled?: boolean }>();
/** Loaded with the first menu button, not with the application (bundle size). */
const Menu = defineAsyncComponent(() => import('openvue/menu'));
const menu = ref<InstanceType<typeof MenuComponent> | null>(null);
const button = ref<{ $el: HTMLElement } | null>(null);
const open = ref(false);
/** The click that waits for the menu's module. */
let waiting: Event | undefined;

/**
 * The menu's own entry has the focus while it is chosen and vanishes with the menu: the button takes it first, so that
 * a dialog opened by the action, or the action itself (`rememberFocus`), knows where to return to (Q-UX-1).
 */
function choose(action: MenuAction): void {
  button.value?.$el.focus();
  action.select();
}

function toItem(action: MenuAction): MenuItem {
  return { key: action.id, label: action.label, icon: action.icon, checked: action.checked === true,
    command: () => choose(action) };
}

const items = computed<MenuItem[]>(() => props.entries.map((entry, index): MenuItem => {
  if (entry.kind === 'separator') {
    return { key: entry.id, separator: true };
  }
  if (entry.kind === 'group') {
    return { key: entry.id, label: entry.label, items: entry.actions.map(toItem),
      // the ids the menu gives its entries
      owns: entry.actions.map((_action, position) => `${props.id}_${index}_${position}`).join(' ') };
  }
  return toItem(entry);
}));

function toggle(event: Event): void {
  if (menu.value === null) {
    waiting = waiting === undefined ? event : undefined;
    return;
  }
  menu.value.toggle(event);
}

/** The focus is on the button, or nowhere: a browser that does not focus a clicked button leaves it on the page. */
function userIsHere(): boolean {
  const focused = document.activeElement;
  return focused === null || focused === document.body || button.value?.$el.contains(focused) === true;
}

watch(menu, (loaded) => {
  const click = waiting;
  waiting = undefined;
  if (loaded !== null && click !== undefined && props.disabled !== true && userIsHere()) {
    loaded.toggle(click, button.value?.$el); // the event is over: it no longer knows the button
  }
}, { flush: 'post' });

/** Back to the button, unless the user has moved on (clicked somewhere else). */
function closed(): void {
  open.value = false;
  if (userIsHere() || document.getElementById(props.id)?.contains(document.activeElement) === true) {
    button.value?.$el.focus();
  }
}

function iconOf(item: MenuItem): IconName | undefined {
  return item.icon as IconName | undefined;
}
defineOptions({ inheritAttrs: false });
const passed = usePassedAttributes();
</script>

<template>
  <span class="ui-menu-button" v-bind="passed">
    <Button
      ref="button"
      class="ui-menu-button__button"
      text
      :aria-label="label"
      :disabled="disabled"
      aria-haspopup="menu"
      :aria-expanded="open ? 'true' : 'false'"
      :aria-controls="open ? id : undefined"
      @click="toggle"
    >
      <slot />
    </Button>
    <Menu :id="id" ref="menu" :model="items" popup @show="open = true" @hide="closed">
      <template #submenulabel="{ item }">
        <span role="group" :aria-label="String(item.label)" :aria-owns="item.owns">
          <span aria-hidden="true">{{ item.label }}</span>
        </span>
      </template>
      <template #item="{ item, props: itemProps }">
        <a v-bind="itemProps.action" class="ui-menu-button__item" :aria-current="item.checked ? 'true' : undefined">
          <UiIcon v-if="iconOf(item)" :name="iconOf(item) ?? 'check'" />
          <span class="ui-menu-button__label">{{ item.label }}</span>
          <UiIcon v-if="item.checked" name="check" />
        </a>
      </template>
    </Menu>
  </span>
</template>

<style>
.ui-menu-button__button.p-button {
  display: inline-flex;
  gap: var(--app-space-2);
  color: var(--app-text);
}

.ui-menu-button__item {
  display: flex;
  align-items: center;
  gap: var(--app-space-2);
}

.ui-menu-button__label {
  flex: 1 1 auto;
}
</style>
