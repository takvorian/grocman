import type { StoreCreateRequest } from '@/api';
import { maxLength, pattern, required, type FormRules, type Validator } from '@/shared/form';
import { textKey } from '@/shared/i18n';
import { HEX_COLOR } from '@/shared/ui';
import { NAME_MAX_LENGTH, NEW_STORE_COLOR, RECEIPT_TEXT_MAX_LENGTH, TEXT_MAX_LENGTH } from './limits';
import type { Store } from './storesApi';

/** W10.1: the values of a store as its form edits them (dialog and panel); its logo has requests of its own. */
export interface StoreForm {
  name: string;
  color: string;
  description: string;
  receiptText: string;
  active: boolean;
}

export const NEW_STORE: StoreForm = {
  name: '', color: NEW_STORE_COLOR, description: '', receiptText: '', active: true,
};

const SPACES = /\p{Zs}+/gu;

/** FM-L-4: the receipt text as the server stores and counts it: trimmed, inner spaces collapsed. */
function storedReceiptText(text: string): string {
  return text.trim().replace(SPACES, ' ');
}

const receiptTextLength: Validator = (value, context) => maxLength(RECEIPT_TEXT_MAX_LENGTH)(
  storedReceiptText(String(value)), context);

export const STORE_RULES: FormRules = {
  name: [required(), maxLength(NAME_MAX_LENGTH)],
  color: [required(), pattern(HEX_COLOR, textKey('web.stores.store.colorInvalid'))],
  description: [maxLength(TEXT_MAX_LENGTH)],
  receiptText: [receiptTextLength],
};

export function storeValues({ name, color, description, receiptText, active }: Store): StoreForm {
  return { name, color, description: description ?? '', receiptText: receiptText ?? '', active };
}

/** The request of the values; an empty description or receipt text is left out. */
export function storeBody({ name, color, description, receiptText, active }: StoreForm): StoreCreateRequest {
  return { name: name.trim(), color, description: description.trim() || undefined,
    receiptText: storedReceiptText(receiptText) || undefined, active };
}
