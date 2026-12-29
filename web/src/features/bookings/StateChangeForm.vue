<script setup lang="ts">
import { computed, useTemplateRef } from 'vue';
import { useReachable } from '@/app/navigation/reachable';
import type { BookingRequest, BookingResult } from '@/shared/booking';
import {
  AmountFields, BookingFields, BookingHeadFields, EntryChoice, FreezerConfirmation, lineOf, PreviewStatus, ProductChoice, ShortageNote,
} from '@/shared/booking/form';
import { useText } from '@/shared/i18n';
import { ReferenceFailure } from '@/shared/record';
import { ACTION_ICON_NAMES } from '@/shared/transitions';
import { PREFILLED_FIELD_CLASS, UiCheckbox, UiDateField, UiIcon, UiMessage, UiRadioGroup, UiSelectField } from '@/shared/ui';
import type { StateAction } from './stateActions';
import { CHANGED_PART, useStateChange } from './stateChange';
import StateChangeEffect from './StateChangeEffect.vue';

/** W20.4, FM-BK-15: the form of a state change, in the dialog of the stock page and as a page of its own. */
const props = defineProps<{ start: Omit<BookingRequest<'stateChange'>, 'kind'> }>();
const emit = defineEmits<{ booked: [result: BookingResult]; changed: []; cancel: [] }>();
/** Where state changes are maintained (W09.2). */
const MAINTENANCE = 'actionsStates';
const UNIT = 'lines[0].unit';
const RESULT_UNIT = 'lines[0].resultAmount.unit';
const { t } = useText();
const canReach = useReachable();
const choice = useTemplateRef('choice');
const { booking, product, entries, entry, hasMoved, given, choose, units, actions, offered, effect, proposals, options, locations,
  freezer, line, hasDueDate, shown, isComplete } = useStateChange(
  props.start, { booked: (result) => emit('booked', result), changed: () => emit('changed') });
const { form } = booking;
const details = computed(() => product.details.value.value);
const actionChoices = computed(() => (offered.value ?? []).map((action) => ({ value: String(action.id), action,
  disabled: action.inactive !== undefined, note: noteOf(action) })));

/** Why an action cannot be booked, or what it no longer does. */
function noteOf({ inactive, toState, withoutTarget }: StateAction): string | undefined {
  if (inactive !== undefined) {
    return inactive === 'action' ? t('web.bookings.stateChange.actionInactive') : t('web.bookings.stateChange.stateInactive', [toState?.name ?? '']);
  }
  return withoutTarget === undefined ? undefined : t('web.bookings.stateChange.targetInactive', [withoutTarget]);
}

const mark = (path: string) => (proposals.isProposed(path) ? { class: PREFILLED_FIELD_CLASS, hint: t('web.booking.proposal.hint') } : {});
const locationMark = computed(() => mark('lines[0].locationId'));
const resultMark = computed(() => mark('lines[0].resultAmount.amount'));
/** An emptied due date is no proposal: the entry then keeps its own. */
const dueMark = computed(() => (line.value.dueDate === '' && !proposals.isProposed('lines[0].dueDate') ? { hint: t('web.bookings.dueKept') } : mark('lines[0].dueDate')));
/** Unlike the due date it is booked empty (D62), once it is known to be. */
const chillMark = computed(() => {
  if (line.value.chillFrom !== '') {
    return mark('lines[0].chillFrom');
  }
  return proposals.isUnknown('lines[0].chillFrom') ? { hint: t('web.booking.proposal.unknownDay') }
    : proposals.isLeftEmpty('lines[0].chillFrom') || effect.outdated.value ? { hint: t('web.bookings.correction.noChillFrom') } : {};
});

defineExpose({ confirmDiscard: () => booking.confirmDiscard(), startAnew: () => choose(undefined) });
</script>

<template>
  <BookingFields :booking="booking" :book-label="t('web.bookings.stateChange.book')"
    :given="given" :incomplete="product.chosen.value === undefined || !isComplete" @scan="choice?.takeScan($event)" @cancel="emit('cancel')">
    <ProductChoice :id="form.idOf('productId')" ref="choice" :chosen="product.chosen.value" :may-create="false" :blocked="form.busy.value" @choose="choose" />
    <template v-if="product.chosen.value !== undefined">
      <ReferenceFailure :list="product.details" :text="t('web.booking.product.detailsFailed')" :next-field="booking.frameId" />
      <ReferenceFailure :list="entries" :text="t('web.booking.entry.failed')" :next-field="form.idOf('lines[0].stockEntryId')" />
      <EntryChoice v-if="options.length > 0" v-bind="form.bind('lines[0].stockEntryId')" :label="t('web.booking.entry.label')"
        :options="options" :due-type="details?.dueType" :outdated="effect.outdated.value" required />
      <p v-else-if="entries.value.value !== undefined">{{ t('web.booking.entry.none') }}</p>
      <UiMessage v-if="hasMoved" tone="info" politeness="polite">{{ t('web.booking.entry.moved') }}</UiMessage>
      <ReferenceFailure :list="actions.list" :text="t('web.bookings.stateChange.actionsFailed')" :next-field="form.idOf('lines[0].actionId')" />
      <p v-if="offered !== undefined && offered.length === 0">
        {{ entry?.state === undefined ? t('web.bookings.stateChange.noneWithoutState') : t('web.bookings.stateChange.none', [entry.state.name]) }}{{ ' ' }}
        <RouterLink v-if="canReach(MAINTENANCE)" :to="{ name: MAINTENANCE }">{{ t('web.bookings.stateChange.maintain') }}</RouterLink>
        <template v-else>{{ t('web.bookings.stateChange.maintainedAt') }}</template>
      </p>
      <UiRadioGroup v-if="actionChoices.length > 0" v-bind="form.bind('lines[0].actionId')" :label="t('web.bookings.stateChange.action')" :options="actionChoices" required>
        <template #option="{ option: { action } }">
          <UiIcon :name="ACTION_ICON_NAMES[action.icon]" />{{ ' ' }}{{ action.toState === undefined ? action.name
            : t('web.bookings.stateChange.actionTo', [action.name, action.toState.name]) }}
        </template>
      </UiRadioGroup>
    </template>
    <template v-if="product.chosen.value !== undefined && isComplete">
      <UiCheckbox v-bind="form.bind<boolean>('whole')" :label="t('web.bookings.stateChange.whole')" />
      <ReferenceFailure :list="units.list" :text="t('web.booking.amount.unitsFailed')"
        :next-field="form.idOf('whole')" />
      <AmountFields v-if="!form.values.whole" :amount="form.bind('lines[0].amount')" :unit="form.bind('lines[0].unit')"
        :units="units.choices(UNIT)" :units-loading="units.isLoading(UNIT)" />
      <ShortageNote v-for="shortage in booking.shortages.value" :key="shortage.field" :line="lineOf(shortage.field)"
        :shortage="shortage" can-take @take="booking.takeAmount" />
      <div role="group" :aria-label="t('web.bookings.stateChange.result')">
        <AmountFields :label="t('web.bookings.stateChange.result')" :amount="{ ...form.bind('lines[0].resultAmount.amount'), ...resultMark }"
          :unit="form.bind('lines[0].resultAmount.unit')" :units="units.choices(RESULT_UNIT)"
          :units-loading="units.isLoading(RESULT_UNIT)" />
      </div>
      <ReferenceFailure :list="locations.list" :text="t('web.booking.record.locationsFailed')" :next-field="form.idOf('lines[0].locationId')" />
      <UiSelectField v-bind="{ ...form.bind('lines[0].locationId'), ...locationMark }" :label="t('web.booking.record.location')"
        :options="locations.options(line.locationId)" :placeholder="t('web.booking.record.choose')" required />
      <FreezerConfirmation v-if="freezer.isAsked(CHANGED_PART)" :confirmation="form.bind<boolean>('lines[0].confirmNotFreezable')"
        :product="product.chosen.value.name" />
      <UiDateField v-if="hasDueDate" v-bind="{ ...form.bind('lines[0].dueDate'), ...dueMark }" :label="t('web.booking.date.due')" />
      <UiDateField v-bind="{ ...form.bind('lines[0].chillFrom'), ...chillMark }" :label="t('web.booking.date.chillFrom')" />
      <PreviewStatus :preview="effect" :next-field="form.idOf('whole')" />
      <StateChangeEffect :line="shown" :opened="entry?.opened === true" />
      <BookingHeadFields :booking="booking" />
    </template>
  </BookingFields>
</template>
