import { computed, toValue, type ComputedRef, type MaybeRefOrGetter } from 'vue';
import type { BookingTypeResponse } from '@/api';
import { enumKey, useText } from '@/shared/i18n';
import type { ChoiceOption } from '@/shared/ui';

/**
 * W22.3, FM-BK-4: the booking types a key type can be given: those without a key type and its own (`ownId`), in the
 * order of the contract, labelled with their names.
 */
export function useBookingTypeOptions(bookingTypes: MaybeRefOrGetter<readonly BookingTypeResponse[]>,
  ownId?: number): ComputedRef<ChoiceOption[]> {
  const { t } = useText();
  return computed(() => toValue(bookingTypes)
    .filter((entry) => entry.keyType === undefined || entry.keyType.id === ownId)
    .map((entry) => ({ value: entry.bookingType, label: t(enumKey('BookingType', entry.bookingType)) })));
}
