import type { GrocyConnectionResponse } from '@/api';
import { textKey, type TextKey } from '@/shared/i18n';

export type ConnectionStatus = GrocyConnectionResponse['status'];

/**
 * W26.2: what the check found and what the user can do about it. The types fail when the contract gains a status without
 * a text here.
 */
export const CONNECTION_TEXTS: Readonly<Record<ConnectionStatus, TextKey>> = {
  OK: textKey('web.import.connection.status.ok'),
  NO_ADDRESS: textKey('web.import.connection.status.noAddress'),
  NO_KEY: textKey('web.import.connection.status.noKey'),
  KEY_UNUSABLE: textKey('web.import.connection.status.keyUnusable'),
  ADDRESS_REFUSED: textKey('web.import.connection.status.addressRefused'),
  UNREACHABLE: textKey('web.import.connection.status.unreachable'),
  TIMEOUT: textKey('web.import.connection.status.timeout'),
  REDIRECTED: textKey('web.import.connection.status.redirected'),
  ACCESS_REFUSED: textKey('web.import.connection.status.accessRefused'),
  NOT_GROCY: textKey('web.import.connection.status.notGrocy'),
  HTTP_ERROR: textKey('web.import.connection.status.httpError'),
  TOO_LARGE: textKey('web.import.connection.status.tooLarge'),
  VERSION_NOT_SUPPORTED: textKey('web.import.connection.status.versionNotSupported'),
};
