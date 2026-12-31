<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, useTemplateRef, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { locateTab, visibleTabs } from '@/app/navigation/sectionTabs';
import { useSessionStore } from '@/app/stores/session';
import { useText } from '@/shared/i18n';

/**
 * W23.1: the tab bar of a tabbed section (settings), drawn by the shell above every page that belongs to one of its
 * tabs, so that the tab pages themselves only draw their own page header and content. A navigation landmark of real
 * links: the tab of the page (also of its sub-pages) is marked with `aria-current`; switching tabs is a route change,
 * so a page with unsaved changes asks first. On narrow screens the bar scrolls sideways and keeps the selected tab
 * in view: when it opens, after a change of the tab or the language, and when it
 * gets another width. A resize that leaves the width alone (the bars of a phone's browser) leaves a bar scrolled by hand alone.
 */
const { t } = useText();
const route = useRoute();
const router = useRouter();
const session = useSessionStore();
const list = useTemplateRef<HTMLElement>('list');

const located = computed(() => locateTab(route.name));
const tabs = computed(() => (located.value === undefined ? []
  : visibleTabs(located.value.section, (name) => router.hasRoute(name), (permissions) => session.holdsAny(permissions))));

function currentOf(tabRoute: string): 'page' | 'true' | undefined {
  if (located.value?.tab.route !== tabRoute) {
    return undefined;
  }
  return located.value.exact ? 'page' : 'true';
}

/** What stays beside the selected tab, in pixels: free of the shade at the edge, and a part of the next tab shows that there is one. */
const BESIDE = 40;

/** The width of the bar when the selected tab was last brought into view. */
let width: number | undefined;
const widthNow = (): number | undefined => list.value?.getBoundingClientRect().width;

/** Scrolls the bar, never the page, until the selected tab is in view. */
function revealSelected(): void {
  width = widthNow();
  const selected = list.value?.querySelector('[aria-current]');
  if (list.value !== null && selected instanceof Element) {
    const [bar, tab] = [list.value.getBoundingClientRect(), selected.getBoundingClientRect()];
    list.value.scrollLeft += Math.min(tab.left - bar.left - BESIDE, 0) || Math.max(tab.right - bar.right + BESIDE, 0);
  }
}

function resized(): void {
  if (widthNow() !== width) {
    revealSelected();
  }
}

// the texts of another language are of other widths
watch(() => [located.value?.tab.route, ...tabs.value.map(({ key }) => t(key))].join(), revealSelected, { flush: 'post' });
onMounted(() => {
  revealSelected();
  window.addEventListener('resize', resized);
});
onBeforeUnmount(() => window.removeEventListener('resize', resized));
</script>

<template>
  <nav v-if="located !== undefined && tabs.length > 0" class="section-tabs" :aria-label="t(located.section.label)">
    <ul ref="list" class="section-tabs__list">
      <li v-for="tab in tabs" :key="tab.route" class="section-tabs__item">
        <RouterLink class="section-tabs__link" :to="{ name: tab.route }" :aria-current="currentOf(tab.route)">
          {{ t(tab.key) }}
        </RouterLink>
      </li>
    </ul>
  </nav>
</template>

<style scoped>
.section-tabs {
  margin-bottom: var(--app-space-4);
  border-bottom: 1px solid var(--app-border);
}

.section-tabs__list {
  display: flex;
  gap: var(--app-space-1);
  margin: 0;
  padding: 0;
  list-style: none;
  overflow-x: auto;
  scrollbar-width: thin;
  /*
   * More tabs beyond an edge: a shade at that edge (CSS only). The covers scroll with the tabs (`local`) and hide the
   * shades (fixed at the edges, `scroll`) while the list is scrolled to that end or not scrollable at all.
   */
  --section-tabs-shade: color-mix(in srgb, var(--app-text) 45%, transparent);
  background:
    linear-gradient(to right, var(--app-background) 50%, transparent) left / 3rem 100% no-repeat local,
    linear-gradient(to left, var(--app-background) 50%, transparent) right / 3rem 100% no-repeat local,
    linear-gradient(to right, var(--section-tabs-shade), transparent) left / 1.25rem 100% no-repeat scroll,
    linear-gradient(to left, var(--section-tabs-shade), transparent) right / 1.25rem 100% no-repeat scroll;
}

.section-tabs__item {
  flex: none;
}

.section-tabs__link {
  display: block;
  padding: var(--app-space-2) var(--app-space-3);
  color: var(--app-text-muted);
  text-decoration: none;
  white-space: nowrap;
  border-bottom: 3px solid transparent;
}

.section-tabs__link:hover {
  color: var(--app-text);
}

.section-tabs__link:focus-visible {
  outline: 2px solid var(--app-focus);
  outline-offset: -2px;
}

.section-tabs__link[aria-current] {
  color: var(--app-text);
  font-weight: 600;
  border-bottom-color: var(--app-selected);
}

/* N4: in forced colours the coloured marker is gone; the system's highlight marks the selected tab. */
@media (forced-colors: active) {
  .section-tabs__link[aria-current] {
    border-bottom-color: Highlight;
  }
}
</style>
