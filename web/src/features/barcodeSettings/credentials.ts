import { maxLength, required, type Validator } from '@/shared/form';
import { SECRET_MAX_LENGTH } from './limits';
import type { BarcodeService } from './servicesApi';

/**
 * W23.4, Q-SEC-9: what happens to a stored credential (the key, the value of a header) when the form is saved. The
 * stored value itself never reaches the page.
 */
export interface CredentialInput {
  change: 'KEEP' | 'REPLACE' | 'REMOVE';
  /** The new value, only with `REPLACE`. */
  text: string;
}

export const KEEP: CredentialInput = { change: 'KEEP', text: '' };
export const REMOVE: CredentialInput = { change: 'REMOVE', text: '' };
export const replaceWith = (text: string): CredentialInput => ({ change: 'REPLACE', text });

/** `unreadable`: stored, but it no longer decrypts (another GROCMAN_SECRET_KEY), so it must be entered again. */
export type CredentialState = 'none' | 'stored' | 'unreadable';

const withText = (rule: Validator): Validator => (value, context) => {
  const { change, text } = value as CredentialInput;
  return change === 'REPLACE' ? rule(text, context) : undefined;
};

/** A new value must not be empty or too long; the server judges everything else. */
export const CREDENTIAL_RULES: readonly Validator[] = [withText(required()), withText(maxLength(SECRET_MAX_LENGTH))];

/**
 * The state of the key. The server reports a key it can no longer decrypt as not stored; as an own service whose
 * address needs a key cannot be saved without one, "needed, but not stored" means just that. A shipped service may
 * simply not have got its key yet.
 */
export function keyState(service: BarcodeService | undefined): CredentialState {
  if (service === undefined) {
    return 'none'; // a new service
  }
  if (service.keyStored) {
    return 'stored';
  }
  return service.needsKey && service.service === undefined ? 'unreadable' : 'none';
}

/** The state of the value stored for a header; like the server it takes upper and lower case for the same name. */
export function headerState(service: BarcodeService | undefined, name: string): CredentialState {
  const wanted = name.trim().toLowerCase();
  const header = service?.headers.find((stored) => stored.name.toLowerCase() === wanted);
  if (header === undefined) {
    return 'none';
  }
  return header.valueStored ? 'stored' : 'unreadable';
}

/** The service is not asked until a missing credential is entered. */
export function lacksCredential({ keyStored, needsKey, headers }: BarcodeService): boolean {
  return (needsKey && !keyStored) || headers.some(({ valueStored }) => !valueStored);
}
