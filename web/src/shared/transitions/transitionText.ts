import type { Ref as RecordRef } from '@/api';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import type { ReferenceList } from '@/shared/record';
import { NAMES_IN_SENTENCE } from './limits';
import type { Transition } from './transitions';

export interface TransitionText {
  /** "Flour: Cook (fresh → cooked)": a product can have the same action from several states. */
  name: (transition: Transition) => string;
  /** "Cook (fresh → cooked)", where the product is known. */
  change: (transition: Transition) => string;
  /** The due date after the action: "kept", "in 3 days", "in 3 days, unless it was earlier". */
  due: (transition: Transition) => string;
  /** The name of a record as `list` knows it now, with "(inactive)" where it is. */
  current: (list: Pick<ReferenceList<RecordRef & { active: boolean }>, 'records'>, record: RecordRef) => string;
  /** The first of many names, and how many more there are. */
  names: (names: readonly string[]) => string;
  /** W09.3: the products that got a copy. */
  copied: (names: readonly string[]) => string;
}

/** W09.2: a state change in words. */
export function useTransitionText(): TransitionText {
  const { t } = useText();
  const format = useFormat();
  const change = ({ action, fromState, toState }: Transition): string => t('web.states.transition.change',
    [action.name, fromState?.name ?? t('web.states.transition.fresh'), toState.name]);
  function listed(names: readonly string[]): string {
    const further = names.length - NAMES_IN_SENTENCE;
    return further <= 1 ? names.join(', ') : t('web.states.transition.copy.andMore',
      [names.slice(0, NAMES_IN_SENTENCE).join(', '), format.number(further)]);
  }
  return {
    change,
    names: listed,
    copied: (names) => t('web.states.transition.copy.done', [format.number(names.length), listed(names)]),
    name: (transition) => t('web.states.transition.name', [transition.product.name, change(transition)]),
    due({ dueMode, dueDays = 0 }) {
      const days = format.number(dueDays);
      switch (dueMode) {
        case 'KEEP': return t('web.states.transition.due.keep');
        case 'REPLACE': return dueDays === 1 ? t('web.states.transition.due.replaceDay')
          : t('web.states.transition.due.replace', [days]);
        case 'EARLIEST': return dueDays === 1 ? t('web.states.transition.due.earliestDay')
          : t('web.states.transition.due.earliest', [days]);
      }
    },
    current(list, record) {
      const known = list.records.value?.find(({ id }) => id === record.id);
      return known === undefined || known.active ? record.name : t('web.products.choice.inactive', [record.name]);
    },
  };
}
