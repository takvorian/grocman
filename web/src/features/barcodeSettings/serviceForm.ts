import type { BarcodeProviderCreateRequest, BarcodeProviderUpdateRequest } from '@/api';
import { maxLength, required, wholeNumber, type FormRules, type Validator } from '@/shared/form';
import { fromApiNumber, toApiNumber } from '@/shared/format';
import { textKey, type TextKey } from '@/shared/i18n';
import { CREDENTIAL_RULES, KEEP, type CredentialInput } from './credentials';
import {
  ADDRESS_MAX_LENGTH, CONTACT_MAX_LENGTH, DEFAULT_TIMEOUT_SECONDS, HEADER_NAME_MAX_LENGTH, MAX_TIMEOUT_SECONDS,
  MIN_TIMEOUT_SECONDS, NAME_MAX_LENGTH, PATH_MAX_LENGTH,
} from './limits';
import type { BarcodeService, LookupField } from './servicesApi';

export interface HeaderInput {
  name: string;
  value: CredentialInput;
}

export interface PathInput {
  lookupField: LookupField;
  path: string;
}

/** W23.3: the values of a service as its form edits them; the fields are called as in the request. */
export interface ServiceForm {
  name: string;
  active: boolean;
  timeoutSeconds: string;
  contact: string;
  address: string;
  key: CredentialInput;
  headers: HeaderInput[];
  paths: PathInput[];
}

/** An own service needs at least the path of the name (FM-BC-6). */
export const NEW_SERVICE: ServiceForm = {
  name: '', active: true, timeoutSeconds: String(DEFAULT_TIMEOUT_SECONDS), contact: '', address: '', key: KEEP,
  headers: [], paths: [{ lookupField: 'NAME', path: '' }],
};

const withName: Validator = (value) => ((value as PathInput[]).some(({ lookupField }) => lookupField === 'NAME')
  ? undefined : { code: 'REQUIRED', key: textKey('web.barcodeSettings.paths.nameRequired') });

export const SERVICE_RULES: FormRules = {
  name: [required(), maxLength(NAME_MAX_LENGTH)],
  timeoutSeconds: [required(), wholeNumber({ min: MIN_TIMEOUT_SECONDS, max: MAX_TIMEOUT_SECONDS })],
  contact: [maxLength(CONTACT_MAX_LENGTH)],
  address: [required(), maxLength(ADDRESS_MAX_LENGTH)],
  key: CREDENTIAL_RULES,
  'headers[].name': [required(), maxLength(HEADER_NAME_MAX_LENGTH)],
  'headers[].value': CREDENTIAL_RULES,
  paths: [withName],
  'paths[].path': [required(), maxLength(PATH_MAX_LENGTH)],
};

/** For an error of a field that the form of a shipped service does not show. */
export const SERVICE_LABELS: Readonly<Record<string, TextKey>> = {
  name: textKey('web.barcodeSettings.service.name'),
  address: textKey('web.barcodeSettings.service.address'),
  key: textKey('web.barcodeSettings.service.key'),
  headers: textKey('web.barcodeSettings.headers.title'),
  paths: textKey('web.barcodeSettings.paths.title'),
};

export const isShipped = ({ service }: BarcodeService): boolean => service !== undefined;

/** Without any credential: the server never returns one, and none typed before survives a load. */
export function serviceValues(service: BarcodeService): ServiceForm {
  return {
    name: service.name,
    active: service.active,
    timeoutSeconds: fromApiNumber(service.timeoutSeconds),
    contact: service.contact ?? '',
    address: service.address ?? '',
    key: KEEP,
    headers: service.headers.map(({ name }) => ({ name, value: KEEP })),
    paths: service.paths.map(({ lookupField, path }) => ({ lookupField, path })),
  };
}

/** Absent: the key stays as it is; `null`: it is deleted; a text replaces it. */
function keyChange({ change, text }: CredentialInput): Pick<BarcodeProviderUpdateRequest, 'key'> {
  if (change === 'KEEP') {
    return {};
  }
  return { key: change === 'REMOVE' ? null : text };
}

/** A header without value keeps the one stored under its name; to delete a value its header is left out. */
function headerBody({ name, value }: HeaderInput): { name: string; value?: string } {
  return { name: name.trim(), ...(value.change === 'REPLACE' ? { value: value.text } : {}) };
}

function commonBody({ active, timeoutSeconds, contact, key }: ServiceForm) {
  return { active, timeoutSeconds: toApiNumber(timeoutSeconds) ?? DEFAULT_TIMEOUT_SECONDS,
    contact: contact.trim() || undefined, ...keyChange(key) };
}

/** The request of an own service; a credential is sent exactly as typed. */
export function ownServiceBody(values: ServiceForm): BarcodeProviderCreateRequest {
  return { ...commonBody(values), name: values.name.trim(), address: values.address.trim(),
    headers: values.headers.map(headerBody),
    paths: values.paths.map(({ lookupField, path }) => ({ lookupField, path: path.trim() })) };
}

/** The request that changes `service`: of a shipped one only what it lets change is sent (D41 (d)). */
export function changedServiceBody(service: BarcodeService, values: ServiceForm): BarcodeProviderCreateRequest {
  return isShipped(service) ? { ...commonBody(values), name: service.name } : ownServiceBody(values);
}
