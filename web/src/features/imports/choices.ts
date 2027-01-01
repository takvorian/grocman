import type { ImportPreviewRequest } from '@/api';
import { IMPORT_BEHAVIOURS, IMPORT_SCOPES } from '@/shared/i18n/dynamicKeys';
import { textKey, type TextKey } from '@/shared/i18n';

export type ImportScope = ImportPreviewRequest['scope'][number];
export type ImportBehaviour = ImportPreviewRequest['behaviour'];

/** W26.2: what each scope covers; the types fail when the contract gains one without a text here. */
export const SCOPE_TEXTS: Readonly<Record<ImportScope, TextKey>> = {
  MASTER_DATA: textKey('web.import.scope.masterData'),
  STOCK: textKey('web.import.scope.stock'),
  PICTURES: textKey('web.import.scope.pictures'),
};

/** W26.2, D84 (f): what each behaviour means for records that were imported before. */
export const BEHAVIOUR_TEXTS: Readonly<Record<ImportBehaviour, TextKey>> = {
  UPDATE: textKey('web.import.behaviour.update'),
  SKIP: textKey('web.import.behaviour.skip'),
};

export const isScope = (value: string): value is ImportScope => (IMPORT_SCOPES as readonly string[]).includes(value);
export const isBehaviour = (value: string): value is ImportBehaviour =>
  (IMPORT_BEHAVIOURS as readonly string[]).includes(value);
