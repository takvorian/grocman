import type { LocationCreateRequest } from '@/api';
import { maxLength, required, type FormRules } from '@/shared/form';
import { NAME_MAX_LENGTH, TEXT_MAX_LENGTH } from './limits';
import type { Location, LocationType } from './locationsApi';

/** W08.1: the values of a location as its form edits them (dialog and panel). */
export interface LocationForm {
  name: string;
  type: LocationType;
  description: string;
  active: boolean;
}

export const NEW_LOCATION: LocationForm = { name: '', type: 'NORMAL', description: '', active: true };

export const LOCATION_RULES: FormRules = {
  name: [required(), maxLength(NAME_MAX_LENGTH)],
  type: [required()],
  description: [maxLength(TEXT_MAX_LENGTH)],
};

export function locationValues({ name, type, description, active }: Location): LocationForm {
  return { name, type, description: description ?? '', active };
}

/** The request of the values; an empty description is left out. */
export function locationBody({ name, type, description, active }: LocationForm): LocationCreateRequest {
  return { name: name.trim(), type, description: description.trim() || undefined, active };
}
