<script setup lang="ts">
import { computed } from 'vue';
import { fileUrl } from '@/api';
import { textKey, useText } from '@/shared/i18n';
import { RecordMessage, usePictureUpload } from '@/shared/record';
import { UiButton, UiFileField } from '@/shared/ui';
import { PICTURE_ACCEPT, PICTURE_MAX_BYTES, PICTURE_MAX_MEBIBYTES } from './limits';
import type { ProductPage } from './productPage';
import { removePicture, uploadPicture, type Product } from './productsApi';
import ProductSection from './ProductSection.vue';

/** W04.2, FM-P-9: the picture of the product, beside its form: a chosen file is uploaded at once. */
const props = defineProps<{ product: Product; page: ProductPage }>();
const { t } = useText();
const { panel } = props.page;
const label = computed(() => (props.product.pictureFileId === undefined ? t('web.products.picture.choose')
  : t('web.products.picture.replace')));

const upload = usePictureUpload<Product>({
  panel,
  maxBytes: PICTURE_MAX_BYTES,
  tooLarge: textKey('web.products.picture.tooLarge'),
  upload: uploadPicture,
  remove: removePicture,
  question: { title: textKey('web.products.picture.removeTitle'), message: textKey('web.products.picture.removeMessage'),
    confirm: textKey('web.products.picture.remove') },
});
</script>

<template>
  <ProductSection v-if="page.canWrite || product.pictureFileId !== undefined" :title="t('web.products.picture.title')">
    <RecordMessage :changes="panel.besideMessage" />
    <div class="product-picture">
      <img v-if="product.pictureFileId !== undefined" class="product-picture__image" :src="fileUrl(product.pictureFileId)"
        :alt="t('web.products.picture.alt', [product.name])">
      <p v-else class="product-picture__none">{{ t('web.products.picture.none') }}</p>
      <div v-if="page.canWrite" class="product-picture__controls">
        <UiFileField id="product-picture-file" :model-value="upload.file.value" :label="label" :accept="PICTURE_ACCEPT"
          :hint="t('web.products.picture.hint', [String(PICTURE_MAX_MEBIBYTES)])" :disabled="panel.busy.value"
          :errors="upload.errors.value" @update:model-value="upload.choose" />
        <span class="product-picture__status" role="status">{{ upload.uploading.value ? t('web.products.picture.uploading') : '' }}</span>
        <UiButton v-if="product.pictureFileId !== undefined" variant="secondary" icon="delete"
          :label="t('web.products.picture.remove')" :busy="upload.removing.value" :disabled="panel.busy.value"
          @click="upload.remove(product.name)" />
      </div>
    </div>
  </ProductSection>
</template>

<style scoped>
.product-picture {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-4);
  align-items: flex-start;
}

.product-picture__image {
  display: block;
  max-width: min(100%, 16rem);
  max-height: 16rem;
  object-fit: contain;
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
}

.product-picture__none {
  margin: 0;
  color: var(--app-text-muted);
}

.product-picture__controls {
  display: flex;
  flex: 1 1 16rem;
  flex-direction: column;
  gap: var(--app-space-2);
  align-items: flex-start;
  min-width: 0;
}

.product-picture__status:empty {
  display: none;
}
</style>
