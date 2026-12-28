import { watch } from 'vue';
import type { Form } from '@/shared/form';
import { valueAt } from '@/shared/form/paths';
import type { BookingForm } from './bookingForm';
import type { BookingHeadValues } from './bookingHead';
import type { BookingPreview } from './preview';

/** What the preview puts into a field, by its path (`lines[0].dueDate`); `''`: it proposes nothing there. */
export interface FieldProposal {
  readonly path: string;
  readonly value: string | boolean;
}

type FormOfProposals = Pick<Form<object, unknown>, 'values' | 'holdsInput'>;
const shownIn = ({ values }: FormOfProposals, path: string) => valueAt(values, path) as string | boolean;

/** The user has filled in the field: this is what a preview is asked with, and what no proposal replaces. */
export const isEntered = (form: FormOfProposals, path: string): boolean => shownIn(form, path) !== '' && form.holdsInput(path);

export interface Proposals<T> {
  /** What stands in the field is a proposal: it is shown as one (`PREFILLED_FIELD_CLASS`, a hint). */
  isProposed(path: string): boolean;
  /**
   * What is booked for a field, given an answer to the present input (`preview.answer()`): what the user entered, also an
   * emptied field, else what the server proposes. So nothing old is sent when the input changed a moment ago.
   */
  settle(answer: T): (path: string) => string | boolean;
  /** Takes a proposal back because what it was made for has changed; the next answer brings another one. Input stays. */
  withdraw(path: string): void;
}

/**
 * W19.4, W19.5: puts what a preview proposes into the fields the user has not filled in, whenever the server has answered to
 * the present input. A field follows what it depends on (the due date a location) until the user enters something there; an
 * emptied field stays empty. The preview must be asked with the entered fields only (`isEntered`), or the server would answer
 * a proposal of its own as if it were input.
 */
export function useProposals<V extends BookingHeadValues, T>(booking: BookingForm<V>, preview: Pick<BookingPreview<T>, 'pending' | 'value'>,
  proposed: (answer: T) => readonly FieldProposal[]): Proposals<T> {
  const { form } = booking;
  const valueOf = (path: string) => shownIn(form, path);
  const isEmptied = (path: string): boolean => valueOf(path) === '' && form.holdsInput(path);

  // while the input would repeat what was sent nothing is proposed; afterwards the answer that is there still counts
  watch(() => (preview.pending.value || booking.isRepeat() ? undefined : preview.value.value), (answer) => {
    for (const { path, value } of answer === undefined ? [] : proposed(answer)) {
      // an entered field was part of the question, so the answer is no proposal for it; "nothing" would undo an emptied field
      if (!isEntered(form, path) && !(value === '' && isEmptied(path))) {
        booking.propose(path, value);
      }
    }
  }, { immediate: true });

  return {
    isProposed: (path) => valueOf(path) !== '' && !form.holdsInput(path),
    settle(answer) {
      const values = new Map(proposed(answer).map(({ path, value }) => [path, value]));
      return (path) => (form.holdsInput(path) ? valueOf(path) : values.get(path) ?? valueOf(path));
    },
    withdraw(path) {
      if (!form.holdsInput(path)) {
        booking.propose(path, '');
      }
    },
  };
}
