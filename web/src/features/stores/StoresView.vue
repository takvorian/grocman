<script setup lang="ts">
import { computed, onMounted, onScopeDispose, ref, useTemplateRef, watch } from 'vue';
import { isNavigationFailure, NavigationFailureType, useRoute, useRouter } from 'vue-router';
import { useSessionStore } from '@/app/stores/session';
import { revealHeading } from '@/shared/composables/revealHeading';
import { enumKey, useText } from '@/shared/i18n';
import { ListAndPanel } from '@/shared/record';
import { UiMessage, UiPageHeader } from '@/shared/ui';
import { PRODUCT_GROUPS_HASH, PRODUCT_GROUPS_ID, PRODUCT_GROUPS_ROUTE } from './addresses';
import ProductGroupsSection from './ProductGroupsSection.vue';
import StoresSection from './StoresSection.vue';

/**
 * W10: the stores (W10.1) and beside them, on narrow screens below them, the product groups in their order (W10.2,
 * W10.3). Everything that changes them needs MASTERDATA_WRITE (Q-SEC-7: it is absent).
 */
const { t } = useText();
const route = useRoute();
const session = useSessionStore();
const canWrite = computed(() => session.holdsAny(['MASTERDATA_WRITE']));
const storesRevision = ref(0);
const stores = useTemplateRef<InstanceType<typeof StoresSection>>('stores');
const groups = useTemplateRef<InstanceType<typeof ProductGroupsSection>>('groups');

/** On a narrow screen the stores push the groups down until they are loaded: only then their place is known. */
const storesShown = ref(false);
const groupsShown = ref(false);
const complete = computed(() => storesShown.value && groupsShown.value);
let waiting = false;

/** Brings the heading into view if it is not, unless the user has moved on while the page was loading. */
function showGroups(): void {
  waiting = !complete.value;
  const heading = groups.value?.heading ?? null;
  if (complete.value) {
    revealHeading(heading, heading);
  }
}
watch(complete, () => {
  if (waiting) {
    showGroups();
  }
}, { flush: 'post' });

/** W00.2, Q-UX-1: "product groups" leads to their part of the page: its heading takes the focus and comes into view. */
function leadToGroups(): void {
  groups.value?.heading?.focus({ preventScroll: true });
  showGroups();
}
onMounted(() => {
  if (route.hash === PRODUCT_GROUPS_HASH) {
    leadToGroups();
  }
});
/** Also when the address is there already; choosing a record of the part is no reason to move. */
onScopeDispose(useRouter().afterEach((to, _from, failure) => {
  const arrived = failure === undefined || isNavigationFailure(failure, NavigationFailureType.duplicated);
  if (arrived && to.redirectedFrom?.name === PRODUCT_GROUPS_ROUTE) {
    leadToGroups();
  }
}));
</script>

<template>
  <UiPageHeader :title="t('web.stores.title')" />
  <div class="stores">
    <UiMessage v-if="!canWrite" tone="info">
      {{ t('web.stores.readOnly', [t(enumKey('Permission', 'MASTERDATA_WRITE'))]) }}
    </UiMessage>
    <ListAndPanel equal>
      <template #list><StoresSection ref="stores" :can-write="canWrite" @changed="storesRevision += 1"
        @shown="storesShown = true" /></template>
      <template #panel>
        <ProductGroupsSection :id="PRODUCT_GROUPS_ID" ref="groups" :can-write="canWrite"
          :stores-revision="storesRevision" @store-gone="stores?.refresh()" @shown="groupsShown = true" />
      </template>
    </ListAndPanel>
  </div>
</template>

<style scoped>
.stores {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}
</style>
