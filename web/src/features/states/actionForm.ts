import { isApiError, type ActionCreateRequest } from '@/api';
import { maxLength, required, type FormRules } from '@/shared/form';
import { textKey } from '@/shared/i18n';
import type { IconName } from '@/shared/ui';
import { NAME_MAX_LENGTH } from './limits';
import type { OfferedState } from './offeredStates';
import type { Action, ActionIcon } from './statesApi';

/** W09.1: the values of an action as its form edits them (dialog and panel). */
export interface ActionForm {
  name: string;
  icon: ActionIcon;
  /** The id of the proposed state; empty for none. */
  defaultStateId: string;
  active: boolean;
}

export const NEW_ACTION: ActionForm = { name: '', icon: 'OTHER', defaultStateId: '', active: true };

/** The picture of every symbol the contract offers. */
export const ACTION_ICON_NAMES: Readonly<Record<ActionIcon, IconName>> = {
  COOK: 'actionCook', BAKE: 'actionBake', FRY: 'actionFry', GRILL: 'actionGrill', STEAM: 'actionSteam',
  BLANCH: 'actionBlanch', FREEZE: 'actionFreeze', THAW: 'actionThaw', SOAK: 'actionSoak', CUT: 'actionCut',
  PEEL: 'actionPeel', GRATE: 'actionGrate', MIX: 'actionMix', PORTION: 'actionPortion', MARINATE: 'actionMarinate',
  PICKLE: 'actionPickle', FERMENT: 'actionFerment', DRY: 'actionDry', OPEN: 'actionOpen', OTHER: 'actionOther',
};

/** `offered`: the states on offer now; one chosen before it was deactivated or deleted is refused. */
export function actionRules(offered: () => readonly OfferedState[]): FormRules {
  return {
    name: [required(), maxLength(NAME_MAX_LENGTH)],
    icon: [required()],
    defaultStateId: [(value) => (value === '' || offered().some((state) => state.choosable && String(state.id) === value)
      ? undefined : { code: 'STATE_UNAVAILABLE', key: textKey('web.states.action.stateUnavailable') })],
  };
}

export function actionValues({ name, icon, defaultState, active }: Action): ActionForm {
  return { name, icon, defaultStateId: defaultState === undefined ? '' : String(defaultState.id), active };
}

/** The request of the values; without a proposed state the property is left out. */
export function actionBody({ name, icon, defaultStateId, active }: ActionForm): ActionCreateRequest {
  return { name: name.trim(), icon, defaultStateId: defaultStateId === '' ? undefined : Number(defaultStateId), active };
}

/**
 * Saves an action. When the server refuses the proposed state (deactivated or deleted by someone else), the states the
 * page shows are older than the server's: `outdated` has them read again.
 */
export async function savingAction(request: Promise<Action>, outdated: () => void): Promise<Action> {
  try {
    return await request;
  } catch (error) {
    if (isApiError(error) && error.errorsOf('defaultStateId').length > 0) {
      outdated();
    }
    throw error;
  }
}
