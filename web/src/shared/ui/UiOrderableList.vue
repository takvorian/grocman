<script setup lang="ts" generic="Item">
import { computed, nextTick, onBeforeUnmount, ref, useId, useTemplateRef, watch } from 'vue';
import { dropIndex, moveItem, type OrderableTexts } from './orderable';
import { usePassedAttributes } from './passedAttributes';
import UiIcon from './UiIcon.vue';

/**
 * An ordered list whose items the user rearranges (W22.2 "Reihenfolge per Ziehen"; later shopping lists and recipe
 * steps). Three ways, each complete on its own:
 * - pointer (mouse, pen, touch): drag the handle; the list shows the new order while dragging, the item lands where
 *   the pointer is let go; Escape or a cancelled pointer puts it back. Only a release over the list counts: up to one
 *   row (the list's height divided by its items) above or below it and `SIDE_MARGIN` beside it; while the pointer is
 *   farther away the list shows the original order and a release there cancels the move (announced);
 * - keyboard: Space or Enter on the handle picks the item up, the arrow keys (Home, End) carry it, Space or Enter puts
 *   it down, Escape or leaving the handle cancels; every step is announced. Leaving by Tab (Shift+Tab) puts the item
 *   back and the focus on the control after (before) its handle at its own place, as if Tab had been pressed there;
 *   the focus never falls back to the page;
 * - the buttons "move up" and "move down" next to it, for users whose screen reader keeps the arrow keys.
 * The component never reorders `items` itself: it emits `move(from, to)` once per completed move (indexes before the
 * move) and the page changes the order (optimistically, `moveItem`), saves it and puts it back if the server refuses.
 * While `busy` (a save runs) moves are refused, so they reach the server one after the other. Without `editable` the
 * list only shows the items. Texts come from the page (`texts`); the slot `item` ({ item, index, carried }) draws a row.
 * A drag or keyboard move ends as cancelled when `items` change underneath it (a reload, someone else's change), when
 * the pointer is lost (released outside the window, `pointercancel`, the window loses the focus) and on unmount.
 * Limit: the list does not scroll by itself at the edges while dragging; scroll first (wheel, keyboard) or use the
 * keyboard or the move buttons for long distances.
 */
const props = withDefaults(defineProps<{
  items: readonly Item[];
  itemKey: (item: Item) => string | number;
  /** The name of an item in the texts ("Move “Mould”"). */
  itemName: (item: Item) => string;
  /** Accessible name of the list. */
  label: string;
  texts: OrderableTexts;
  editable?: boolean;
  busy?: boolean;
}>(), { editable: true, busy: false });
const emit = defineEmits<{ move: [from: number, to: number] }>();
defineSlots<{ item: (scope: { item: Item; index: number; carried: boolean }) => unknown }>();
defineOptions({ inheritAttrs: false });
const passed = usePassedAttributes();
const instructionsId = useId();
const list = useTemplateRef<HTMLOListElement>('list');

type Part = 'handle' | 'up' | 'down';
interface PointerDrag {
  id: number;
  /**
   * The middle of each item when the drag began, in the order before it, measured from the top of the list: the
   * targets stay put while the preview moves the items, and follow the list when the page scrolls.
   */
  middles: number[];
  /** The last position of the pointer in the window, to find the target again after scrolling. */
  clientX: number;
  clientY: number;
  /** The pointer is too far away from the list: a release there cancels the move. */
  outside: boolean;
}
interface Carrying {
  /** The carried item, as it was picked up (for the announcements, also when `items` change). */
  item: Item;
  from: number;
  to: number;
  pointer?: PointerDrag;
}

const carrying = ref<Carrying>();
const announcement = ref('');
/** A repeated announcement (ArrowUp at the top) differs by this mark, so screen readers read it again. */
const REPEAT_MARK = '\u00A0';
const shown = computed(() => {
  const current = carrying.value;
  return current === undefined ? props.items : moveItem(props.items, current.from, current.to);
});
const carriedKey = computed(() => {
  const current = carrying.value;
  const item = current === undefined ? undefined : props.items[current.from];
  return item === undefined ? undefined : props.itemKey(item);
});
const locked = computed(() => props.busy || !props.editable);

/** The key of an item as the `data-orderable-key` of its buttons. */
function keyText(item: Item): string {
  return String(props.itemKey(item));
}

function indexOf(item: Item): number {
  const key = props.itemKey(item);
  return props.items.findIndex((candidate) => props.itemKey(candidate) === key);
}

function announce(text: (name: string, position: number, count: number) => string, item: Item, index: number): void {
  const next = text(props.itemName(item), index + 1, props.items.length);
  announcement.value = announcement.value === next ? `${next}${REPEAT_MARK}` : next;
}

/** After the order changed the element of an item may have moved (and lost the focus): focus it again. */
async function focusLater(item: Item, part: Part): Promise<void> {
  await nextTick();
  const key = keyText(item);
  const buttons = Array.from(list.value?.querySelectorAll<HTMLButtonElement>('[data-orderable-part]') ?? [])
    .filter((button) => button.dataset.orderableKey === key);
  const wanted = buttons.find((button) => button.dataset.orderablePart === part && !button.disabled)
    ?? buttons.find((button) => button.dataset.orderablePart === 'handle');
  wanted?.focus();
}

function pickUp(item: Item, pointer?: PointerDrag): void {
  const from = indexOf(item);
  carrying.value = { item, from, to: from, pointer };
  announce(props.texts.picked, item, from);
}

function carryTo(target: number): void {
  const current = carrying.value;
  if (current === undefined) {
    return;
  }
  const to = Math.max(0, Math.min(target, props.items.length - 1));
  carrying.value = { ...current, to };
  announce(props.texts.moved, current.item, to);
  void focusLater(current.item, 'handle');
}

function finish(): Carrying | undefined {
  const current = carrying.value;
  carrying.value = undefined;
  stopListening();
  return current;
}

function drop(): void {
  const done = finish();
  if (done === undefined) {
    return;
  }
  announce(props.texts.dropped, done.item, done.to);
  if (done.from !== done.to) {
    emit('move', done.from, done.to);
  }
  void focusLater(done.item, 'handle');
}

function cancel(refocus: boolean): void {
  const done = finish();
  if (done === undefined) {
    return;
  }
  const back = indexOf(done.item);
  if (back >= 0) {
    announce(props.texts.cancelled, done.item, back);
  }
  if (refocus && back >= 0) {
    void focusLater(done.item, 'handle');
  }
}

/** The order changed underneath a move (a reload, someone else's change): the old indexes mean nothing any more. */
watch(() => props.items.map((item) => props.itemKey(item)).join('\u0000'), () => cancel(false));

/** Where the arrow keys carry an item; `undefined` for any other key. */
function keyTarget(key: string, to: number): number | undefined {
  const targets: Record<string, number> = { ArrowUp: to - 1, ArrowDown: to + 1, Home: 0, End: props.items.length - 1 };
  return targets[key];
}

/** Set by Tab (Shift+Tab) on the handle of a carried item: the direction the focus is leaving in. */
let leavingForward: boolean | undefined;

function onHandleKey(event: KeyboardEvent, item: Item): void {
  const current = carrying.value;
  leavingForward = event.key === 'Tab' ? !event.shiftKey : undefined;
  if (event.key === ' ' || event.key === 'Enter') {
    event.preventDefault();
    if (current === undefined && !locked.value) {
      pickUp(item);
    } else if (current !== undefined && current.pointer === undefined) {
      drop();
    }
    return;
  }
  if (current === undefined) {
    return;
  }
  if (event.key === 'Escape') {
    event.preventDefault();
    cancel(true);
    return;
  }
  const target = keyTarget(event.key, current.to);
  if (target !== undefined && current.pointer === undefined) {
    event.preventDefault();
    carryTo(target);
  }
}

/** Everything Tab can reach, in document order (what the browser follows without positive `tabindex`). */
const TABBABLE = 'a[href], button, input, select, textarea, [tabindex]';

function tabbables(): HTMLElement[] {
  return Array.from(document.querySelectorAll<HTMLElement>(TABBABLE))
    .filter((element) => element.tabIndex >= 0 && !element.matches(':disabled') && element.closest('[inert]') === null);
}

function handleOf(item: Item): HTMLElement | undefined {
  const key = keyText(item);
  return Array.from(list.value?.querySelectorAll<HTMLElement>('[data-orderable-part="handle"]') ?? [])
    .find((handle) => handle.dataset.orderableKey === key);
}

/**
 * After a keyboard move was left by Tab: the rows are back in their order, which may have taken the focus from the
 * control Tab reached. The focus goes where Tab would have gone from the handle at the item's own place: the next
 * control (`forward`) or the previous one; the handle itself if there is none.
 */
async function focusBesideHandle(item: Item, forward: boolean): Promise<void> {
  await nextTick();
  const handle = handleOf(item);
  if (handle === undefined) {
    return;
  }
  const reachable = tabbables();
  const at = reachable.indexOf(handle);
  (reachable[forward ? at + 1 : at - 1] ?? handle).focus();
}

/** Leaving the handle (Tab, a click elsewhere) cancels a keyboard move; refocusing after a step is not leaving. */
function onHandleBlur(): void {
  const forward = leavingForward;
  leavingForward = undefined;
  setTimeout(() => {
    const current = carrying.value;
    const active = document.activeElement;
    const onHandle = active instanceof HTMLElement && active.dataset.orderablePart === 'handle'
      && active.dataset.orderableKey === String(carriedKey.value);
    if (current === undefined || current.pointer !== undefined || onHandle) {
      return;
    }
    cancel(false);
    if (forward !== undefined) {
      void focusBesideHandle(current.item, forward); // left by Tab; a click elsewhere keeps its focus
    }
  }, 0);
}

function listTop(): number {
  return list.value?.getBoundingClientRect().top ?? 0;
}

function itemMiddles(): number[] {
  const top = listTop();
  return Array.from(list.value?.children ?? []).map((element) => {
    const box = element.getBoundingClientRect();
    return box.top - top + box.height / 2;
  });
}

const PRIMARY_BUTTON = 0;
const NO_BUTTONS = 0;
/** How far beside the list (px) a release still counts. */
const SIDE_MARGIN = 16;

/** Whether a pointer at (`clientX`, `clientY`) is near enough to the list for a release to count (see above). */
function nearList(clientX: number, clientY: number): boolean {
  const box = list.value?.getBoundingClientRect();
  if (box === undefined) {
    return false;
  }
  const row = props.items.length === 0 ? 0 : box.height / props.items.length;
  return clientY >= box.top - row && clientY <= box.bottom + row
    && clientX >= box.left - SIDE_MARGIN && clientX <= box.right + SIDE_MARGIN;
}

/** Carries the dragged item to where the pointer (window position) is over the list now; far away: back home. */
function followPointer(clientX: number, clientY: number): void {
  const current = carrying.value;
  if (current?.pointer === undefined) {
    return;
  }
  const outside = !nearList(clientX, clientY);
  const to = outside ? current.from : dropIndex(current.pointer.middles, current.from, clientY - listTop());
  carrying.value = { ...current, to, pointer: { ...current.pointer, clientX, clientY, outside } };
}

// While a pointer drags, its events are followed on the window: the dragged element may be moved in the document,
// which would end a pointer capture.
function onPointerMove(event: PointerEvent): void {
  if (carrying.value?.pointer?.id !== event.pointerId) {
    return;
  }
  if (event.buttons === NO_BUTTONS) {
    cancel(true); // released where the page did not see it (outside the window)
    return;
  }
  followPointer(event.clientX, event.clientY);
}

/** Scrolling (wheel, keys, any scrolling container) moves the list under a pointer that stays still. */
function onScroll(): void {
  const pointer = carrying.value?.pointer;
  if (pointer !== undefined) {
    followPointer(pointer.clientX, pointer.clientY);
  }
}

function onWindowBlur(): void {
  if (carrying.value?.pointer !== undefined) {
    cancel(false);
  }
}

function onPointerUp(event: PointerEvent): void {
  if (carrying.value?.pointer?.id !== event.pointerId) {
    return;
  }
  followPointer(event.clientX, event.clientY);
  if (carrying.value.pointer.outside) {
    cancel(true);
  } else {
    drop();
  }
}

function onPointerCancel(event: PointerEvent): void {
  if (carrying.value?.pointer?.id === event.pointerId) {
    cancel(true);
  }
}

function onWindowKey(event: KeyboardEvent): void {
  if (event.key === 'Escape' && carrying.value?.pointer !== undefined) {
    cancel(true);
  }
}

function startListening(): void {
  window.addEventListener('pointermove', onPointerMove);
  window.addEventListener('pointerup', onPointerUp);
  window.addEventListener('pointercancel', onPointerCancel);
  window.addEventListener('keydown', onWindowKey);
  window.addEventListener('blur', onWindowBlur);
  window.addEventListener('scroll', onScroll, { capture: true, passive: true });
}

function stopListening(): void {
  window.removeEventListener('pointermove', onPointerMove);
  window.removeEventListener('pointerup', onPointerUp);
  window.removeEventListener('pointercancel', onPointerCancel);
  window.removeEventListener('keydown', onWindowKey);
  window.removeEventListener('blur', onWindowBlur);
  window.removeEventListener('scroll', onScroll, { capture: true });
}

function onPointerDown(event: PointerEvent, item: Item): void {
  if (event.button !== PRIMARY_BUTTON || locked.value || carrying.value !== undefined) {
    return;
  }
  event.preventDefault(); // no text selection, no scrolling on touch
  (event.currentTarget as HTMLElement).focus();
  pickUp(item, { id: event.pointerId, middles: itemMiddles(), clientX: event.clientX, clientY: event.clientY,
    outside: false });
  startListening();
}

function step(item: Item, delta: number): void {
  const from = indexOf(item);
  const to = from + delta;
  if (locked.value || carrying.value !== undefined || to < 0 || to >= props.items.length) {
    return;
  }
  emit('move', from, to);
  announce(props.texts.dropped, item, to);
  void focusLater(item, delta < 0 ? 'up' : 'down');
}

onBeforeUnmount(() => {
  carrying.value = undefined;
  stopListening();
});
</script>

<template>
  <div v-bind="passed" class="ui-orderable" :class="{ 'ui-orderable--carrying': carrying !== undefined }">
    <p v-if="editable" :id="instructionsId" class="visually-hidden">{{ texts.instructions }}</p>
    <ol ref="list" class="ui-orderable__list" :aria-label="label">
      <li v-for="(item, index) in shown" :key="itemKey(item)" class="ui-orderable__item"
        :class="{ 'ui-orderable__item--carried': itemKey(item) === carriedKey }">
        <span v-if="editable" class="ui-orderable__controls">
          <button
            type="button"
            class="ui-orderable__handle"
            data-orderable-part="handle"
            :data-orderable-key="keyText(item)"
            :aria-label="texts.handle(itemName(item))"
            :aria-describedby="instructionsId"
            :aria-pressed="itemKey(item) === carriedKey"
            :aria-disabled="busy || undefined"
            @keydown="onHandleKey($event, item)"
            @blur="onHandleBlur"
            @pointerdown="onPointerDown($event, item)"
          >
            <UiIcon name="dragHandle" />
          </button>
          <button
            type="button"
            class="ui-orderable__step"
            data-orderable-part="up"
            :data-orderable-key="keyText(item)"
            :aria-label="texts.moveUp(itemName(item))"
            :disabled="index === 0"
            :aria-disabled="busy || undefined"
            @click="step(item, -1)"
          >
            <UiIcon name="moveUp" />
          </button>
          <button
            type="button"
            class="ui-orderable__step"
            data-orderable-part="down"
            :data-orderable-key="keyText(item)"
            :aria-label="texts.moveDown(itemName(item))"
            :disabled="index === shown.length - 1"
            :aria-disabled="busy || undefined"
            @click="step(item, 1)"
          >
            <UiIcon name="moveDown" />
          </button>
        </span>
        <div class="ui-orderable__content">
          <slot name="item" :item="item" :index="index" :carried="itemKey(item) === carriedKey" />
        </div>
      </li>
    </ol>
    <p class="visually-hidden" aria-live="assertive" aria-atomic="true">{{ announcement }}</p>
  </div>
</template>

<style>
.ui-orderable__list {
  margin: 0;
  padding: 0;
  list-style: none;
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
}

.ui-orderable--carrying {
  user-select: none;
}

.ui-orderable__item {
  display: flex;
  align-items: center;
  gap: var(--app-space-2);
  padding: var(--app-space-1) var(--app-space-2);
  background: var(--app-surface);
  border-bottom: 1px solid var(--app-border);
}

.ui-orderable__item:last-child {
  border-bottom: 0;
}

.ui-orderable__item--carried {
  position: relative;
  z-index: 1;
  background: var(--app-background);
  outline: 2px dashed var(--app-selected);
  outline-offset: -2px;
}

.ui-orderable__controls {
  display: inline-flex;
  flex: none;
  align-items: center;
}

/* Q-UX-1 (tablets): targets for a finger; the handle takes the touch gesture itself instead of scrolling the page. */
.ui-orderable__handle,
.ui-orderable__step {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 2.75rem;
  height: 2.75rem;
  padding: 0;
  color: var(--app-text-muted);
  background: none;
  border: 0;
  border-radius: 6px;
}

.ui-orderable__step {
  width: 2.25rem;
  cursor: pointer;
}

.ui-orderable__handle {
  cursor: grab;
  touch-action: none;
}

.ui-orderable--carrying .ui-orderable__handle {
  cursor: grabbing;
}

.ui-orderable__handle:hover,
.ui-orderable__step:hover:not(:disabled) {
  background: var(--app-background);
}

.ui-orderable__handle[aria-pressed='true'] {
  color: var(--app-selected-text);
  background: var(--app-selected);
}

.ui-orderable__step:disabled,
.ui-orderable__controls [aria-disabled='true'] {
  cursor: default;
  opacity: 0.4;
}

.ui-orderable__content {
  flex: 1 1 auto;
  min-width: 0;
}
</style>
