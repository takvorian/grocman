<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, useId, useTemplateRef, watch } from 'vue';
import type { ApiError } from '@/api';
import { useSessionStore } from '@/app/stores/session';
import { confirm } from '@/shared/composables/confirmation';
import { TRY_AGAIN, useStoredMessages, type StoredText } from '@/shared/form';
import { useFormat } from '@/shared/format';
import { textKey, useText } from '@/shared/i18n';
import { reasonOf, useLabelPreview, type PreviewJob } from '@/shared/labels';
import { ListAndPanel, ReferenceFailure } from '@/shared/record';
import { UiButton, UiMessage, UiPageHeader } from '@/shared/ui';
import FileTabStatus from './FileTabStatus.vue';
import { NotReady, useFileTab } from './fileTab';
import { FORMAT_FIELD, useFormatChoice } from './formatChoice';
import FormatSection from './FormatSection.vue';
import { createLabelsPdf, loadTestPage, type PrintListEntry } from './labelsApi';
import { useLabelTexts } from './labelTexts';
import PrintListSection from './PrintListSection.vue';
import { usePrintList } from './printList';
import SheetPreview from './SheetPreview.vue';

/**
 * W27: printing QR labels. The products on the print list, the format and the start position, the sheets as they will be
 * printed, and the PDF. The list belongs to the user, not to the tab: whenever the page is shown again, it and the
 * formats are read again, and a change based on an outdated state is refused and said.
 */
const { t } = useText();
const format = useFormat();
const messages = useStoredMessages();
const session = useSessionStore();
const canWrite = computed(() => session.holdsAny(['MASTERDATA_WRITE']));
const page = useTemplateRef<HTMLElement>('page');

const list = usePrintList();
const texts = useLabelTexts(list);
const choice = useFormatChoice();

const names = computed(() => new Map(list.entries.value.map(({ product }) => [product.id, product.name])));
const nameList = (entries: readonly PrintListEntry[]): string[] => entries.map(({ product }) => product.name);

/** W27.3: with the label texts as they are typed; only the preview may have them (D42 o). */
function previewJob(): PreviewJob | undefined {
  const { format: { value: chosen }, start: { value: start } } = choice;
  return chosen === undefined || start === undefined || !list.loaded.value ? undefined : { format: chosen, start,
    items: list.entries.value.map(({ product, copies }) => {
      const labelText = texts.draftOf(product);
      return labelText === undefined ? { productId: product.id, copies } : { productId: product.id, copies, labelText };
    }) };
}

/** What the server refuses can be outdated here: a format or a product that is gone. */
function readAgain(error: ApiError): void {
  if (error.errorsOf('formatId').length > 0) {
    void choice.formats.refresh();
  }
  if (error.fieldErrors.some(({ code }) => code === 'UNKNOWN_ID')) {
    void readList();
  }
}
const preview = useLabelPreview(previewJob, readAgain);
const answer = computed(() => preview.value.value);
const previewRefusal = computed<StoredText | undefined>(() => {
  const refused = answer.value?.refused;
  return refused === undefined ? undefined
    : reasonOf(refused.error, refused.language, nameList(list.entries.value));
});
const sheetCount = computed(() => answer.value?.preview?.sheets.length ?? 0);

/** In the background: that it fails is no news, the next change says so. */
async function readList(): Promise<void> {
  await list.read().catch(() => undefined);
}
function shownAgain(): void {
  if (document.visibilityState === 'visible') {
    void readList();
    void choice.formats.refresh();
  }
}
onMounted(() => document.addEventListener('visibilitychange', shownAgain));
onBeforeUnmount(() => document.removeEventListener('visibilitychange', shownAgain));

const statusId = useId();
let printed: readonly PrintListEntry[] = [];
const file = useFileTab(statusId, (error, language) => {
  readAgain(error);
  return reasonOf(error, language, nameList(printed));
});

/** What the page shows but the labels would not have, or what is missing. */
function obstacle(): StoredText | undefined {
  const unsaved = texts.unsaved();
  if (unsaved.length > 0) {
    return { key: textKey('web.labels.pdf.unsavedTexts'), args: [unsaved.join(', ')] };
  }
  const unsavedCopies = list.unsavedCopies();
  if (unsavedCopies.length > 0) {
    return { key: textKey('web.labels.pdf.invalidCopies'), args: [unsavedCopies.join(', ')] };
  }
  if (list.entries.value.length === 0) {
    return { key: textKey('web.labels.pdf.nothing') };
  }
  return choice.start.value === undefined ? { key: textKey('web.labels.pdf.noFormat') } : undefined;
}

/**
 * The message goes when what was missing is there or something else is missing; a refusal of the server stays until it
 * is closed.
 */
let missing: StoredText | undefined;
watch(() => [texts.unsaved().length, list.unsavedCopies().length, list.entries.value.length, choice.start.value], () => {
  if (missing !== undefined && file.refusal.value === missing
    && JSON.stringify(obstacle()) !== JSON.stringify(missing)) {
    file.dismiss();
  }
});

const failures = (): number => list.failures.value + texts.failures.value;
/**
 * The changes that had failed when the user pressed the button, or the last key before it. One that fails later was
 * still being saved then: the answer may come before the click is over, and the user has not seen it.
 */
let knownFailures = 0;
/** Keys that press the button. */
const PRESSING_KEYS: readonly string[] = ['Enter', ' '];
function noticeInput(event: Event): void {
  if (!(event instanceof KeyboardEvent && PRESSING_KEYS.includes(event.key))) {
    knownFailures = failures();
  }
}

/** Why there is no PDF now; a change that failed under the user's hands counts once. */
function hindrance(): StoredText | undefined {
  const isFailed = failures() !== knownFailures;
  knownFailures = failures();
  missing = isFailed ? undefined : obstacle();
  return isFailed ? { key: textKey('web.labels.pdf.changeFailed') } : missing;
}

async function readPdf(): Promise<Blob> {
  // a label text or a number that is being saved
  await texts.editing.settled();
  await list.settling();
  const reason = hindrance();
  const { format: { value: chosen }, start: { value: startPosition } } = choice;
  if (reason !== undefined || chosen === undefined || startPosition === undefined) {
    throw new NotReady(reason ?? { key: textKey('web.labels.pdf.noFormat') });
  }
  printed = list.entries.value;
  return createLabelsPdf({ formatId: chosen.id, startPosition,
    items: printed.map(({ product, copies }) => ({ productId: product.id, copies })) });
}

/** W27.4, W27.6 */
async function createPdf(): Promise<void> {
  const reason = list.settling() === undefined && !texts.isSaving() ? hindrance() : undefined;
  if (reason !== undefined) {
    file.refuse(reason);
    return;
  }
  if (await file.open(t('web.labels.pdf.creating'), readPdf) && await confirm({
    title: textKey('web.labels.printed.title'), message: textKey('web.labels.printed.message'),
    confirm: textKey('web.labels.clear.confirm'), cancel: textKey('web.labels.clear.keep') })) {
    await list.clear(printed);
  }
}

function testPrint(): void {
  const { format: { value: chosen } } = choice;
  if (chosen !== undefined) {
    void file.open(t('web.labels.pdf.creating'), () => loadTestPage(chosen.id));
  }
}
</script>

<template>
  <div ref="page" class="labels" @pointerdown.capture="noticeInput" @keydown.capture="noticeInput">
    <UiPageHeader :title="t('web.labels.title')">
      <template #actions>
        <UiButton variant="secondary" :label="t('web.labels.testPrint')" :busy="file.busy.value"
          :disabled="choice.format.value === undefined" @click="testPrint" />
        <UiButton icon="download" :label="t('web.labels.pdf.create')" :busy="file.busy.value" @click="createPdf" />
      </template>
    </UiPageHeader>
    <p class="labels__scale">{{ t('web.labels.scaleHint') }}</p>
    <FileTabStatus :id="statusId" :tab="file" />
    <ListAndPanel>
      <template #list>
        <PrintListSection :list="list" :texts="texts" :can-write="canWrite" :page="page" />
        <FormatSection :choice="choice" />
      </template>
      <template #panel>
        <ReferenceFailure :list="preview" :text="t('web.labels.sheet.failed')" :next-field="FORMAT_FIELD" />
        <UiMessage v-if="previewRefusal !== undefined" politeness="polite">
          {{ messages.text(previewRefusal, TRY_AGAIN) }}
        </UiMessage>
        <p v-if="answer?.preview !== undefined" class="labels__needed" role="status">
          {{ t('web.labels.sheet.needed', [format.number(answer.preview.totalLabels), format.number(sheetCount)]) }}
        </p>
        <SheetPreview v-if="answer !== undefined && answer.refused === undefined" :format="answer.format"
          :start="answer.start" :preview="answer.preview" :names="names" :loading="preview.loading.value"
          @start="choice.startText.value = String($event)" />
      </template>
    </ListAndPanel>
  </div>
</template>

<style scoped>
.labels {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
}

.labels__scale,
.labels__needed {
  margin: 0;
}
</style>
