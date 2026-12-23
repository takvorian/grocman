import type { StateCreateRequest } from '@/api';
import { maxLength, pattern, required, type FormRules } from '@/shared/form';
import { textKey } from '@/shared/i18n';
import { HEX_COLOR } from '@/shared/ui';
import { NAME_MAX_LENGTH } from './limits';
import type { State } from './statesApi';

/** W09.1: the values of a state as its form edits them (dialog and panel). */
export interface StateForm {
  name: string;
  /** `#RRGGBB`. */
  color: string;
  active: boolean;
}

/** A neutral grey, readable in both colour schemes, until the user picks a colour. */
const NEW_STATE_COLOR = '#6B7280';

export const NEW_STATE: StateForm = { name: '', color: NEW_STATE_COLOR, active: true };

export const STATE_RULES: FormRules = {
  name: [required(), maxLength(NAME_MAX_LENGTH)],
  color: [required(), pattern(HEX_COLOR, textKey('web.states.state.colorInvalid'))],
};

export function stateValues({ name, color, active }: State): StateForm {
  return { name, color, active };
}

export function stateBody({ name, color, active }: StateForm): StateCreateRequest {
  return { name: name.trim(), color, active };
}
