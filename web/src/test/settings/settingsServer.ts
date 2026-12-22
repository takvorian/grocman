import type { SettingResponse, SystemInfoResponse } from '@/api';
import { installationSettings, jsonResponse, problemResponse, type FakeServer } from '../fakeServer';

/**
 * The settings endpoints of the backend for tests of the settings pages (W23): `GET`/`PUT /settings` with a version per
 * entry as `SettingsAdministration` does it (all or nothing, 409 when a version does not match, `null` resets and keeps
 * the row, an absent value keeps a secret, secrets never returned), plus `GET /system/info`.
 */
export interface SettingsServer {
  /** The values of the secrets as the server stored them (never sent to the client). */
  readonly secrets: Map<string, string>;
  /** Someone else changes a setting (another browser): value and version change on the server. */
  changeElsewhere(key: string, value: SettingResponse['value'] | null): void;
  /** The bodies of the `PUT /settings` requests, in order. */
  putBodies(): Promise<unknown[]>;
}

/** A field error of one value: `code` and `message`, or `undefined` when the value is accepted. */
export type ValueCheck = (key: string, value: unknown) => { code: string; message: string } | undefined;

interface Change {
  key: string;
  value?: unknown;
  version?: number;
}

/** The general settings as the backend declares them (GeneralSettings), with defaults and the enums' values. */
export function generalSettings(overrides: Record<string, Partial<SettingResponse>> = {}): SettingResponse[] {
  const base = installationSettings().map((setting): SettingResponse => {
    const { value, ...rest } = setting;
    const enums: Record<string, Partial<SettingResponse>> = {
      'general.weekStart': { enumName: 'DayOfWeek', allowedValues: ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY',
        'FRIDAY', 'SATURDAY', 'SUNDAY'] },
      'general.colorScheme': { enumName: 'ColorScheme', allowedValues: ['LIGHT', 'DARK', 'SYSTEM'] },
    };
    return { ...rest, defaultValue: value, ...enums[setting.key] };
  });
  // ordered by key, as the server sends them
  return base.map((setting) => ({ ...setting, ...overrides[setting.key] }))
    .toSorted((left, right) => left.key.localeCompare(right.key));
}

export const SYSTEM_INFO: SystemInfoResponse = {
  version: '0.1.0-test', databaseProduct: 'H2', databaseVersion: '2.4.240', defaultTimeZone: 'Europe/Berlin',
  serverTime: '2026-12-18T11:30:00.123456Z',
};

/** The setting without its value (a secret, a reset value: the server omits it). */
export function withoutValue(setting: SettingResponse): SettingResponse {
  const copy = { ...setting };
  delete copy.value;
  return copy;
}

function stripSecret(setting: SettingResponse): SettingResponse {
  return setting.secret ? withoutValue(setting) : setting;
}

/** Installs the endpoints on the fake server; the settings live in `server.settings` (read by the preferences too). */
export function installSettingsServer(server: FakeServer, settings: SettingResponse[],
  options: { check?: ValueCheck; systemInfo?: SystemInfoResponse } = {}): SettingsServer {
  server.settings = settings.map(stripSecret);
  const secrets = new Map<string, string>();

  function write(setting: SettingResponse, value: unknown): SettingResponse {
    const version = (setting.version ?? -1) + 1;
    const rest = withoutValue(setting);
    if (setting.secret) {
      if (typeof value === 'string') {
        secrets.set(setting.key, value);
      } else {
        secrets.delete(setting.key);
      }
      return { ...rest, stored: typeof value === 'string', version };
    }
    return value === null ? { ...rest, stored: false, version }
      : { ...rest, value: value as SettingResponse['value'], stored: true, version };
  }

  function fieldErrors(changes: Change[]): { field: string; code: string; message: string }[] {
    return changes.flatMap((change, index) => {
      const setting = server.settings.find((candidate) => candidate.key === change.key);
      if (setting === undefined) {
        return [{ field: `settings[${index}].key`, code: 'SETTING_UNKNOWN', message: 'Unknown setting.' }];
      }
      if (!('value' in change)) {
        return setting.secret ? [] : [{ field: `settings[${index}].value`, code: 'REQUIRED', message: 'Required.' }];
      }
      const problem = change.value === null ? undefined : options.check?.(change.key, change.value);
      return problem === undefined ? [] : [{ field: `settings[${index}].value`, ...problem }];
    });
  }

  server.on('GET', '/api/v1/settings', () => jsonResponse(server.settingsForCaller()));
  server.on('PUT', '/api/v1/settings', async (request) => {
    const { settings: changes } = await request.json() as { settings: Change[] };
    const errors = fieldErrors(changes);
    if (errors.length > 0) {
      return problemResponse(400, 'VALIDATION_FAILED', 'Invalid input.', { errors });
    }
    // each conflicting entry is named (M1-B0 (9)); absent secrets are no change and never conflict
    const conflicts = changes.flatMap((change, index) => ('value' in change && change.version
      !== server.settings.find((setting) => setting.key === change.key)?.version
      ? [{ field: `settings[${index}].version`, code: 'CONCURRENT_MODIFICATION', message: 'Changed meanwhile.' }]
      : []));
    if (conflicts.length > 0) {
      return problemResponse(409, 'CONCURRENT_MODIFICATION', 'Changed meanwhile.', { errors: conflicts });
    }
    server.settings = server.settings.map((setting) => {
      const change = changes.find((candidate) => candidate.key === setting.key);
      return change === undefined || !('value' in change) ? setting : write(setting, change.value);
    });
    return jsonResponse(server.settingsForCaller());
  });
  server.on('GET', '/api/v1/system/info', () => jsonResponse(options.systemInfo ?? SYSTEM_INFO));

  return {
    secrets,
    changeElsewhere(key, value) {
      server.settings = server.settings.map((setting) => (setting.key === key ? write(setting, value) : setting));
    },
    putBodies: () => Promise.all(server.requestsTo('PUT', '/api/v1/settings')
      .map((request) => request.clone().json() as Promise<unknown>)),
  };
}
