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

/** The user has emptied the field: it stays empty and is booked empty, whatever the server proposes. */
export const isEmptied = (form: FormOfProposals, path: string): boolean => shownIn(form, path) === '' && form.holdsInput(path);

/** Takes back what was entered in a field because it is about nothing any more: it holds what was proposed last, and takes the next proposal. */
export function withdrawInput(form: Pick<Form<object, unknown>, 'set' | 'loaded'>, path: string): void {
  form.set(path, valueAt(form.loaded.value, path));
}

export interface ProposalOptions<T> {
  /** What an answer proposes. Asked again when the form changes, so it may depend on it (nothing for a field whose basis is empty). */
  proposed: (answer: T) => readonly FieldProposal[];
  /** Every field on the page a proposal can go into: when the server cannot be asked, those without input are unchecked. */
  fields: () => readonly string[];
  /**
   * The fields the latest answer asks for although they are not filled in: a confirmation that was not on the page when the button was
   * pressed (`useFreezerConfirmations.unconfirmed`).
   */
  demanded?: () => readonly string[];
  /**
   * Whether the answer says something beyond the input that the user must have seen before it is booked (a correction that closes the
   * entry). With it, a booking the server could not be asked about is stopped once also when it proposes nothing.
   */
  mustBeSeen?: (answer: T) => boolean;
}

/** What proposals need of a form: a `BookingForm`, or a booking that is a part of another form (the first stock of a product, W05.4). */
export interface ProposalTarget<V extends object> extends Pick<BookingForm<BookingHeadValues>, 'isOpen' | 'propose' | 'beforeSending'> {
  readonly form: Pick<Form<V, unknown>, 'values' | 'holdsInput'>;
}

export interface Proposals {
  /** What stands in the field is a proposal: it is shown as one (`PREFILLED_FIELD_CLASS`, a hint). */
  isProposed(path: string): boolean;
  /** Takes a proposal back because what it was made for has changed; the next answer brings another one. Input stays. */
  withdraw(path: string): void;
  /**
   * D62: the field is empty and booked so (`leaveEmpty`): the user has emptied it, or the answer to the present input proposes nothing there.
   * Any other empty field is one nobody knows about: an answer to an earlier input says nothing about this one. The request does not name it,
   * and the server decides.
   */
  isLeftEmpty(path: string): boolean;
  /** The field is empty, the server could not be asked, and the user has not emptied it: the page says that the booking sets it. */
  isUnknown(path: string): boolean;
}

/**
 * W19.4, W19.5: puts what a preview proposes into the fields the user has not filled in, whenever the server has answered to
 * the present input. A field follows what it depends on (the due date a location) until the user enters something there; an
 * emptied field stays empty. The preview must be asked with the entered fields only (`isEntered`), or the server would answer
 * a proposal of its own as if it were input.
 *
 * What is booked is what the form showed when the button was pressed (D62, FM-BK-6): `request` of the form gets these values and
 * reads nothing else. So before a booking is sent, the proposals shown must be those for the present input. If they are not yet
 * known, the server is asked first; if that changes anything the user sees, nothing is booked: the form shows the new values, says
 * which (`booking.notice`), and the next press books. If the server cannot be asked, input alone can be booked at once; anything
 * else is said to be unchecked, and a further press with the same input books what is shown. A booking that proposes nothing but does
 * more than its input says names that with `mustBeSeen`: the same check then makes sure that it was on the page.
 */
export function useProposals<V extends object, T>(booking: ProposalTarget<V>,
  preview: Pick<BookingPreview<T>, 'pending' | 'value' | 'answer' | 'failed'>,
  { proposed, fields, demanded = () => [], mustBeSeen }: ProposalOptions<T>): Proposals {
  const { form } = booking;
  /** What an answer would change about the form as it is shown. */
  const changedBy = (answer: T): FieldProposal[] => proposed(answer)
    .filter(({ path, value }) => !form.holdsInput(path) && shownIn(form, path) !== value);

  // held back from the press until the request is answered, and while the input would repeat it; the latest answer counts then
  watch(() => {
    const answer = booking.isOpen() && !preview.pending.value ? preview.value.value : undefined;
    return answer === undefined ? [] : changedBy(answer);
  }, (changes) => changes.forEach(({ path, value }) => booking.propose(path, value)), { immediate: true });

  /** The input of which was said that its proposals could not be checked: the next press books it. */
  let unchecked: string | undefined;
  booking.beforeSending(async () => {
    const input = JSON.stringify(form.values);
    const isTold = unchecked === input;
    unchecked = undefined;
    if (isTold && preview.value.value === undefined) {
      return undefined;
    }
    // a question that failed is not pending either, but it has told the user nothing
    const wasShown = !preview.pending.value && preview.value.value !== undefined;
    const answer = await preview.answer();
    if (answer.state === 'answered') {
      const changed = [...changedBy(answer.value).map(({ path }) => path), ...demanded()];
      if (changed.length > 0) {
        return { reason: 'changed', fields: changed };
      }
      return !wasShown && mustBeSeen?.(answer.value) === true ? { reason: 'effect', fields: [] } : undefined;
    }
    if (answer.state === 'none' || isTold || (mustBeSeen === undefined && fields().every((path) => form.holdsInput(path)))) {
      return undefined;
    }
    unchecked = input;
    return { reason: fields().length === 0 ? 'unforeseen' : 'unchecked', fields: [] };
  });

  return {
    isProposed: (path) => shownIn(form, path) !== '' && !form.holdsInput(path),
    withdraw(path) {
      if (!form.holdsInput(path)) {
        booking.propose(path, '');
      }
    },
    isLeftEmpty: (path) => shownIn(form, path) === '' && (form.holdsInput(path) || (!preview.pending.value && preview.value.value !== undefined)),
    isUnknown: (path) => shownIn(form, path) === '' && !form.holdsInput(path) && preview.failed.value,
  };
}
