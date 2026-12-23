<script setup lang="ts">
import { computed, ref, useTemplateRef, watch } from 'vue';
import { useRoute } from 'vue-router';
import { useSessionStore } from '@/app/stores/session';
import { enumKey, useText } from '@/shared/i18n';
import { ListAndPanel } from '@/shared/record';
import { UiMessage, UiPageHeader } from '@/shared/ui';
import { PRODUCT_GROUPS_HASH, PRODUCT_GROUPS_ID } from './addresses';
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
const groups = useTemplateRef<HTMLElement>('groups');

/** On a narrow screen the stores push the groups down until they are loaded: only then their place is known. */
const storesShown = ref(false);
const groupsShown = ref(false);

/** W00.2: "product groups" in the navigation leads to their part of the page. */
watch(() => storesShown.value && groupsShown.value && route.hash === PRODUCT_GROUPS_HASH, (wanted) => {
  if (wanted) {
    groups.value?.scrollIntoView({ block: 'start' });
  }
}, { flush: 'post' });
</script>

<template>
  <UiPageHeader :title="t('web.stores.title')" />
  <div class="stores">
    <UiMessage v-if="!canWrite" tone="info">
      {{ t('web.stores.readOnly', [t(enumKey('Permission', 'MASTERDATA_WRITE'))]) }}
    </UiMessage>
    <ListAndPanel equal>
      <template #list><StoresSection :can-write="canWrite" @changed="storesRevision += 1"
        @shown="storesShown = true" /></template>
      <template #panel>
        <div :id="PRODUCT_GROUPS_ID" ref="groups">
          <ProductGroupsSection :can-write="canWrite" :stores-revision="storesRevision" @store-gone="storesRevision += 1"
            @shown="groupsShown = true" />
        </div>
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
