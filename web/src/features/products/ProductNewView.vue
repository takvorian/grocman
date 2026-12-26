<script setup lang="ts">
import { useRouter } from 'vue-router';
import type { Ref as RecordRef } from '@/api';
import { navigateAfterSave, type LeaveRequests } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { UiPageHeader } from '@/shared/ui';
import ProductCreation from './ProductCreation.vue';
import { ProductsRoute } from './routeNames';

/** W05: the page of a new product; "save" opens the product, "save & next" stays for the next one. */
const { t } = useText();
const router = useRouter();

async function created({ id }: RecordRef, form: LeaveRequests): Promise<void> {
  await navigateAfterSave(form, router, { name: ProductsRoute.DETAIL, params: { id } });
}
</script>

<template>
  <UiPageHeader :title="t('web.products.new')" />
  <ProductCreation @created="created" @cancel="router.push({ name: ProductsRoute.LIST })" />
</template>
