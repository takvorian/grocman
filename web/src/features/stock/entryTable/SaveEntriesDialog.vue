<script setup lang="ts">
import { computed, ref, useTemplateRef } from 'vue';
import { BookingFields, BookingHeadFields, FreezerConfirmation, PreviewStatus } from '@/shared/booking/form';
import { returnFocusWhenDisabled } from '@/shared/composables/focusReturn';
import type { StoredText } from '@/shared/form';
import { useFormat } from '@/shared/format';
import { textKey, useText } from '@/shared/i18n';
import { ReferenceFailure } from '@/shared/record';
import { UiButton, UiCheckbox, UiDialog, UiMessage, UiSelectField } from '@/shared/ui';
import type { EntryReview, EntrySave } from './entrySave';
import { useEntryTexts } from './plannedEntries';
import { useSaveForm } from './saveForm';

/**
 * W06.6, FM-BK-11, FM-BK-16: what a save of the table will book, as the server says, before it is booked: which entries move where, which
 * are corrected, and what happens beyond the cells entered (marked, and first). What needs a decision is asked here.
 */
const props = defineProps<{ saving: EntrySave; review: EntryReview }>();
const { t } = useText();
const format = useFormat();
const { plan } = useEntryTexts();
const { booking, preview, freezer, transferHead, planned, seen, mayRepeat, isUndetermined, isOld, shownHead } = useSaveForm(props.saving, props.review);
const { form } = booking;

/** More are not read one by one; those that need attention come first, and all are shown on request. */
const SHOWN = 50;
const showsAll = ref(false);

const entries = computed(() => {
  const all = props.review.states.flatMap((state, index) => {
    const entry = planned.value.get(state.row.id);
    return entry === undefined ? [] : [{ ...plan(state, index, entry), isAsked: freezer.isAsked(state.row.id) }];
  });
  const rank = ({ isAsked, hasMore }: (typeof all)[number]): number => (isAsked ? 0 : hasMore ? 1 : 2);
  return all.sort((left, right) => rank(left) - rank(right) || left.index - right.index);
});
/** A confirmation that is asked for is on the page, however many there are. */
const listed = computed(() => (showsAll.value ? entries.value
  : entries.value.slice(0, Math.max(SHOWN, entries.value.filter(({ isAsked }) => isAsked).length))));

const counted = (isCounted: (entry: { transferred: boolean; corrected: boolean }) => boolean): number =>
  seen.value?.entries.filter(isCounted).length ?? 0;
const summary = computed(() => {
  const moved = counted(({ transferred }) => transferred);
  const corrected = counted(({ corrected: isCorrected }) => isCorrected);
  const unbooked = counted((entry) => !entry.transferred && !entry.corrected);
  return [
    ...(moved === 0 ? [] : [t('web.stockEntries.save.moved', [format.number(moved)])]),
    ...(corrected === 0 ? [] : [t('web.stockEntries.save.corrected', [format.number(corrected)])]),
    ...(unbooked === 0 ? [] : [t('web.stockEntries.save.unbooked', [format.number(unbooked)])]),
  ];
});
const books = computed(() => seen.value?.transfer !== undefined || seen.value?.correction !== undefined);
const bookLabel = computed(() => (props.saving.arrived.value ? t('web.stockEntries.save.repeat')
  : isUndetermined.value ? t('web.stockEntries.save.determine') : books.value ? t('web.stockEntries.save.book') : t('web.form.save')));
const passesFreezer = computed(() => seen.value?.entries.some(({ freezing, thawing }) => freezing || thawing) === true);

/** An unchanged date is not sent, so the freezer changes it: the way to keep it has to be said. */
const setsDueDates = computed(() => seen.value?.entries.some(({ freezing, thawing, dueDate, dueDateOld }) => (freezing || thawing) && dueDate !== dueDateOld) === true);

const confirmations = useTemplateRef<HTMLElement>('confirmations');
const fields = useTemplateRef<HTMLElement>('fields');
returnFocusWhenDisabled(() => confirmations.value, () => mayRepeat.value);
returnFocusWhenDisabled(() => fields.value, () => mayRepeat.value);

/** The table is not about one product: no scan goes anywhere here. */
const scanNotUsed = (code: string): Promise<StoredText> => Promise.resolve({ key: textKey('web.stockEntries.scanNotUsed'), args: [code] });

async function close(): Promise<void> {
  // nothing is left to ask about once the entries hold everything; while it is sent again the view stays, as with every save
  if ((props.saving.arrived.value && !form.busy.value) || await booking.confirmDiscard()) {
    props.saving.close();
  }
}
</script>

<template>
  <UiDialog open size="large" :title="t('web.stockEntries.save.title')" :close-label="t('web.dialog.close')" @close="close">
    <BookingFields :booking="booking" :book-label="bookLabel"
      :cancel-label="t('web.form.keepEditing')" :further-scan="scanNotUsed"
      :found-out="saving.arrived.value ? t('web.stockEntries.save.arrived') : undefined" @cancel="close">
      <UiMessage v-if="review.changed > review.states.length" tone="info" politeness="polite">
        {{ t('web.stockEntries.save.first', [format.number(review.changed), format.number(review.states.length)]) }}
      </UiMessage>
      <PreviewStatus :preview="preview" :next-field="booking.frameId" />
      <p v-if="isOld" class="save-entries__line">{{ t('web.stockEntries.save.old') }}</p>
      <template v-if="seen !== undefined">
        <div role="status">
          <p v-for="line in summary" :key="line" class="save-entries__line">{{ line }}</p>
        </div>
        <p v-if="mayRepeat" class="save-entries__line">{{ t('web.stockEntries.save.fixed') }}</p>
        <fieldset ref="confirmations" role="presentation" class="save-entries__fields" :disabled="mayRepeat">
          <ul class="save-entries__list" :aria-label="t('web.stockEntries.save.list')">
            <li v-for="entry in listed" :key="entry.id" class="save-entries__entry">
              <p class="save-entries__line"><strong>{{ entry.name }}</strong> · {{ t(entry.kind) }}</p>
              <ul class="save-entries__changes">
                <li v-for="sentence in entry.sentences" :key="sentence">{{ sentence }}</li>
              </ul>
              <div v-if="entry.isAsked" class="save-entries__question" role="group" :aria-label="entry.name">
                <FreezerConfirmation :confirmation="form.bind<boolean>(`entries[${entry.index}].confirmNotFreezable`)" :product="entry.product" />
              </div>
            </li>
          </ul>
        </fieldset>
        <div v-if="entries.length > listed.length">
          {{ t('web.grid.problem.more', [format.number(entries.length - listed.length)]) }}
          <UiButton variant="quiet" :label="t('web.grid.problem.showAll')" @click="showsAll = true" />
        </div>
        <fieldset ref="fields" role="presentation" class="save-entries__fields" :disabled="mayRepeat">
          <div v-if="passesFreezer">
            <UiCheckbox v-bind="form.bind<boolean>('useDefaults')" :label="t('web.stockEntries.save.useDefaults')" />
            <p v-if="setsDueDates" class="save-entries__line">{{ t('web.stockEntries.save.keepDate') }}</p>
          </div>
          <template v-if="seen.transfer !== undefined">
            <ReferenceFailure :list="transferHead.types" :text="t('web.booking.form.keysFailed')" :next-field="form.idOf('transferKeyId')" />
            <UiSelectField v-if="transferHead.hasKeys.value" v-bind="form.bind('transferKeyId')" :label="t('web.stockEntries.save.transferKey')"
              :options="transferHead.keys.value" :required="seen.transfer.keyRequired"
              :placeholder="seen.transfer.keyRequired ? t('web.booking.form.chooseKey') : t('web.booking.form.noKey')" />
          </template>
          <BookingHeadFields v-if="books" :booking="shownHead" :key-label="t('web.stockEntries.save.correctionKey')" />
        </fieldset>
      </template>
    </BookingFields>
  </UiDialog>
</template>

<style scoped>
/* only there to switch off what is inside */
.save-entries__fields {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
  min-width: 0;
  padding: 0;
  margin: 0;
  border: 0;
}

.save-entries__fields:disabled {
  opacity: 0.7;
}

.save-entries__line {
  margin: 0;
}

.save-entries__list {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
  padding: 0;
  margin: 0;
  list-style: none;
}

.save-entries__entry {
  padding-block-start: var(--app-space-2);
  border-block-start: 1px solid var(--app-border);
  overflow-wrap: anywhere;
}

.save-entries__question {
  margin-block-start: var(--app-space-2);
}

.save-entries__changes {
  padding-inline-start: 1.5rem;
  margin: 0;
}
</style>
