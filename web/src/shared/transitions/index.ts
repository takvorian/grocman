/** FM-ST, W09.2, W09.3, W04.5: the state changes of products, for the page of the states and the page of a product. */
export { ACTION_ICON_NAMES } from './actionIcons';
export { default as TransitionCopyDialog } from './TransitionCopyDialog.vue';
export { default as TransitionDialog } from './TransitionDialog.vue';
export { default as TransitionFields } from './TransitionFields.vue';
export { default as TransitionList } from './TransitionList.vue';
export {
  NEW_TRANSITION, noticeRefusedRecords, TRANSITION_LABELS, transitionBody, transitionRules, transitionValues,
  useTransitionChoices, type TransitionChoices, type TransitionForm,
} from './transitionForm';
export {
  countTransitions, createTransition, deleteTransition, loadTransition, updateTransition, useTransitionLists,
  type Transition, type TransitionLists,
} from './transitions';
export { useTransitionText } from './transitionText';
