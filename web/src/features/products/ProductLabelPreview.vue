<script setup lang="ts">
import { computed } from 'vue';
import { useReading } from '@/shared/composables/useReading';
import { TRY_AGAIN, useStoredMessages, type StoredText } from '@/shared/form';
import { useText } from '@/shared/i18n';
import {
  firstFormat, LabelPicture, loadAllFormats, loadDefaultFormatId, placesOf, reasonOf, useLabelPreview, type PreviewJob,
} from '@/shared/labels';
import { ReferenceFailure, useReferenceList } from '@/shared/record';
import type { Product } from './productsApi';

/**
 * W04.8, FM-QR-3: one label of the product on the default format, as the server wraps and cuts its text, also while the
 * text is typed (`draft`): as a picture, and in words for who does not see it.
 */
const props = defineProps<{ product: Product; draft: string | undefined; /** Takes the focus once a failure is over. */ nextField: string }>();
const { t } = useText();
const messages = useStoredMessages();
const ELLIPSIS = '…';

const formats = useReferenceList(loadAllFormats);
const defaultId = useReading(loadDefaultFormatId);
void defaultId.load();
const format = computed(() => (formats.records.value === undefined || defaultId.loading.value ? undefined
  : firstFormat(formats.records.value, defaultId.value.value)));

function job(): PreviewJob | undefined {
  const { id, name, labelText } = props.product;
  // without a draft the server prints what is saved: `saved` only makes the preview follow it
  return format.value === undefined ? undefined : { format: format.value, start: 1, saved: [name, labelText],
    items: [{ productId: id, copies: 1, ...(props.draft === undefined ? {} : { labelText: props.draft }) }] };
}
const preview = useLabelPreview(job, (error) => {
  if (error.errorsOf('formatId').length > 0) { // changed meanwhile
    void formats.refresh();
  }
});
const answer = computed(() => preview.value.value);
const refusal = computed<StoredText | undefined>(() => (answer.value?.refused === undefined ? undefined
  : reasonOf(answer.value.refused.error, answer.value.refused.language, [props.product.name])));
const place = computed(() => {
  const sheet = answer.value?.preview?.sheets[0];
  return answer.value === undefined || sheet === undefined ? undefined : placesOf(answer.value.format, sheet)[0];
});
const lines = computed(() => place.value?.label?.lines.map(({ text }) => text) ?? []);
/** What the label would show if it had the room. */
const wanted = computed(() => (props.draft ?? props.product.labelText ?? '').trim() || props.product.name);
const isCut = computed(() => lines.value.at(-1)?.endsWith(ELLIPSIS) === true && !wanted.value.endsWith(ELLIPSIS));
const direction = computed(() => (place.value?.label?.lines.some(({ rightToLeft }) => rightToLeft) === true ? 'rtl'
  : undefined));
</script>

<template>
  <div class="label-preview">
    <ReferenceFailure :list="formats" :text="t('web.labels.format.failed')" :next-field="nextField" />
    <ReferenceFailure :list="preview" :text="t('web.products.qrCode.previewFailed')" :next-field="nextField" />
    <p v-if="refusal !== undefined" role="status">{{ messages.text(refusal, TRY_AGAIN) }}</p>
    <p v-else-if="formats.records.value !== undefined && !defaultId.loading.value && format === undefined">
      {{ t('web.labels.format.none') }}
    </p>
    <template v-else-if="answer !== undefined && place !== undefined">
      <div class="label-preview__label" :class="{ 'label-preview__label--loading': preview.loading.value }"
        :style="{ '--label-ratio': answer.format.labelWidth / answer.format.labelHeight }">
        <LabelPicture :format="answer.format" :code="answer.preview" :place="place" />
      </div>
      <p role="status" class="label-preview__words">
        {{ t('web.products.qrCode.onLabel', [answer.format.name]) }}
        <bdi :dir="direction">{{ lines.join(' / ') }}</bdi>
        <template v-if="isCut"> – {{ t('web.products.qrCode.cut') }}</template>
      </p>
    </template>
  </div>
</template>

<style scoped>
.label-preview {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-2);
}

.label-preview p {
  margin: 0;
}

/* Paper is white in the dark scheme too. */
.label-preview__label {
  width: min(100%, 20rem);
  aspect-ratio: var(--label-ratio);
  overflow: hidden;
  background: var(--app-paper);
  border: 1px solid var(--app-border-strong);
}

.label-preview__label--loading {
  opacity: 0.6;
}

.label-preview__words {
  overflow-wrap: anywhere;
}
</style>
