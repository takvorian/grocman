<script setup lang="ts">
import { computed } from 'vue';
import { productQrCodeUrl } from '@/api';
import { useText } from '@/shared/i18n';
import type { LabelFormat, LabelPreview } from './labelsApi';
import type { Place } from './places';
import { pictureBox } from './qrPicture';
import { unjoined } from './unjoined';

/**
 * W27.3: one label as it is printed, drawn in millimetres: the code, and the lines of the text where the server placed
 * them. The browser has not the font of the PDF, so each line is fitted to the width it has in print. A line from right to
 * left is given in reading order; the browser sets it from its right end. The place's name says all this in words.
 */
const props = defineProps<{ format: LabelFormat; code: Pick<LabelPreview, 'codeX' | 'codeY' | 'codeSize'> | undefined;
  place: Place }>();
const { t } = useText();

const MILLIMETRES_PER_POINT = 25.4 / 72;
/** The word on a skipped label takes at most this share of its width and height. */
const WORD_SHARE = { width: 9, height: 4 };

const picture = computed(() => (props.code === undefined || props.place.label === undefined ? undefined
  : { ...pictureBox(props.place.label.productId, props.code), url: productQrCodeUrl(props.place.label.productId) }));
const fontSize = computed(() => props.format.fontSize * MILLIMETRES_PER_POINT);
type Line = NonNullable<Place['label']>['lines'][number];
const directionOf = ({ rightToLeft }: Line): 'rtl' | 'ltr' => (rightToLeft ? 'rtl' : 'ltr');
/** Where a line begins: at its right end when it is read from there. */
const startOf = ({ x, width, rightToLeft }: Line): number => (rightToLeft ? x + width : x);
const wordSize = computed(() => Math.min(props.format.labelWidth / WORD_SHARE.width,
  props.format.labelHeight / WORD_SHARE.height));
</script>

<template>
  <svg class="label-picture" :viewBox="`0 0 ${format.labelWidth} ${format.labelHeight}`" aria-hidden="true">
    <template v-if="place.label !== undefined">
      <image v-if="picture !== undefined" :href="picture.url" :x="picture.x" :y="picture.y" :width="picture.size"
        :height="picture.size" />
      <text v-for="(line, index) in place.label.lines" :key="index" class="label-picture__line"
        :x="startOf(line)" :y="line.baseline" :font-size="fontSize"
        :textLength="line.width > 0 ? line.width : undefined" lengthAdjust="spacingAndGlyphs"
        :dir="directionOf(line)" :direction="directionOf(line)">{{ unjoined(line.text) }}</text>
    </template>
    <text v-else-if="place.state === 'skipped'" class="label-picture__used" :x="format.labelWidth / 2"
      :y="format.labelHeight / 2" :font-size="wordSize" text-anchor="middle" dominant-baseline="middle">{{
        t('web.labels.sheet.used') }}</text>
  </svg>
</template>

<style scoped>
.label-picture {
  display: block;
  width: 100%;
  height: 100%;
}

/* As close as the browser gets to the font of the PDF (DejaVu Sans Condensed). */
.label-picture__line {
  font-family: 'DejaVu Sans Condensed', 'Arial Narrow', Arial, sans-serif;
  fill: #000;
  white-space: pre;
}

.label-picture__used {
  fill: #55556a;
}
</style>
