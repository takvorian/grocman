import type { ProductGroupCreateRequest } from '@/api';
import { maxLength, required, type FormRules } from '@/shared/form';
import { NAME_MAX_LENGTH, TEXT_MAX_LENGTH } from './limits';
import type { ProductGroup } from './storesApi';

/** W10.2: the values of a product group as its form edits them (dialog and panel). */
export interface GroupForm {
  name: string;
  description: string;
  active: boolean;
}

export const NEW_GROUP: GroupForm = { name: '', description: '', active: true };

export const GROUP_RULES: FormRules = {
  name: [required(), maxLength(NAME_MAX_LENGTH)],
  description: [maxLength(TEXT_MAX_LENGTH)],
};

export function groupValues({ name, description, active }: ProductGroup): GroupForm {
  return { name, description: description ?? '', active };
}

/** The request of the values; an empty description is left out. */
export function groupBody({ name, description, active }: GroupForm): ProductGroupCreateRequest {
  return { name: name.trim(), description: description.trim() || undefined, active };
}
