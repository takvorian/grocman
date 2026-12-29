import { computed, shallowReadonly, shallowRef, watch, type Ref } from 'vue';
import type { BookingForm } from './bookingForm';
import type { BookingHeadValues } from './bookingHead';

/**
 * FM-BK-6, D54: what decides which fields a form shows, or what they offer, when it follows from what was read (an entry, its actions). While the
 * form may not change (`isOpen`) it stays as it was: after a lost answer the entry is read again, perhaps as the booking left it, and a field
 * that went then would take its value out of the request that is to be repeated.
 */
export function whileOpen<T, V extends BookingHeadValues>(booking: Pick<BookingForm<V>, 'isOpen'>, source: () => T): Readonly<Ref<T>> {
  const present = computed(source);
  const kept = shallowRef<T>(present.value) as Ref<T>;
  // at once: a booking may be sent before the page has been drawn again
  watch(() => (booking.isOpen() ? { now: present.value } : undefined), (open) => {
    if (open !== undefined) {
      kept.value = open.now;
    }
  }, { flush: 'sync' });
  return shallowReadonly(kept);
}
