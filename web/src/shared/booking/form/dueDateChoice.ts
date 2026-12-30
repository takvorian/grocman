import { watch } from 'vue';
import type { BookingForm } from './bookingForm';
import type { BookingHeadValues } from './bookingHead';
import { withdrawInput } from './proposals';

/** W20.3: which due date a mixture gets; `OWN`: the one in the field. */
export type DueDateRule = 'EARLIEST' | 'LATEST' | 'OWN';

/** The fields have these names in every form, as in the request. */
export interface DueDateChoiceValues extends BookingHeadValues {
  dueDateRule: DueDateRule;
  /** What the result gets, whatever the rule: that of the preview, or the user's own. It is what is booked. */
  dueDate: string;
}

export const RULE_FIELD = 'dueDateRule';
export const DATE_FIELD = 'dueDate';

/**
 * W20.3, FM-BK-14: the earliest, the latest or an own due date, drawn with `<DueDateChoice>`. One field shows the date that is booked:
 * a rule fills it with the date of the preview, and whoever enters another one has chosen their own. Going back to a rule takes
 * the own date back.
 */
export function useDueDateChoice(booking: BookingForm<DueDateChoiceValues>): void {
  const { form } = booking;
  watch(() => form.holdsInput(DATE_FIELD), (hasInput) => {
    if (hasInput) {
      form.set(RULE_FIELD, 'OWN' satisfies DueDateRule);
    }
  });
  watch(() => form.values.dueDateRule, (rule) => {
    if (rule !== 'OWN') {
      withdrawInput(form, DATE_FIELD);
    }
  });
}
