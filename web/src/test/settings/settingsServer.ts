import type { SettingResponse, SystemInfoResponse } from '@/api';
import { installationSettings, jsonResponse, problemResponse, type FakeServer } from '../fakeServer';
import { shippedTexts } from '../shippedTexts';

/**
 * The settings endpoints of the backend for tests of the settings pages (W23): `GET`/`PUT /settings` with a version per
 * entry as `SettingsAdministration` does it (all or nothing, 409 when a version does not match, `null` resets and keeps
 * the row, an absent value keeps a secret, secrets never returned; a stored secret is led to another destination only
 * together with a new value or its deletion, D56 (b)), plus `GET /system/info`.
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

/** The server's text in the language the request asks for. */
export function answerText(request: Request, key: string): string {
  const language = request.headers.get('Accept-Language')?.startsWith('de') === true ? 'de' : 'en';
  const text = shippedTexts(language).get(key);
  if (text === undefined) {
    throw new Error(`no text ${key}`);
  }
  return text;
}

/** The settings of one owner (the installation, a user), as `SettingsAdministration` changes them. */
class SettingRows {
  readonly secrets = new Map<string, string>();

  constructor(private readonly rows: { settings: SettingResponse[] }, private readonly check: ValueCheck | undefined,
    private readonly destinations: Readonly<Record<string, readonly string[]>>) {}

  find(key: string): SettingResponse | undefined {
    return this.rows.settings.find((setting) => setting.key === key);
  }

  write(key: string, value: unknown): void {
    this.rows.settings = this.rows.settings.map((setting) => (setting.key === key ? this.written(setting, value) : setting));
  }

  private written(setting: SettingResponse, value: unknown): SettingResponse {
    const version = (setting.version ?? -1) + 1;
    const rest = withoutValue(setting);
    if (setting.secret) {
      if (typeof value === 'string') {
        this.secrets.set(setting.key, value);
      } else {
        this.secrets.delete(setting.key);
      }
      return { ...rest, stored: typeof value === 'string', version };
    }
    return value === null ? { ...rest, stored: false, version }
      : { ...rest, value: value as SettingResponse['value'], stored: true, version };
  }

  /** The secrets whose destination a change gives another value. */
  private ledElsewhere(changes: readonly Change[]): { secret: SettingResponse; by: string[] }[] {
    const changed = changes.filter(({ key, value }) => {
      const setting = this.find(key);
      return JSON.stringify(value ?? setting?.defaultValue) !== JSON.stringify(setting?.value ?? setting?.defaultValue);
    }).map(({ key }) => key);
    return Object.entries(this.destinations).flatMap(([key, sentTo]) => {
      const secret = this.find(key);
      const by = sentTo.filter((destination) => changed.includes(destination));
      return secret === undefined || by.length === 0 ? [] : [{ secret, by }];
    });
  }

  private fieldErrors(changes: readonly Change[]): { field: string; code: string; message: string }[] {
    return changes.flatMap((change, index) => {
      const setting = this.find(change.key);
      if (setting === undefined) {
        return [{ field: `settings[${index}].key`, code: 'SETTING_UNKNOWN', message: 'Unknown setting.' }];
      }
      if (!('value' in change)) {
        return setting.secret ? [] : [{ field: `settings[${index}].value`, code: 'REQUIRED', message: 'Required.' }];
      }
      const problem = change.value === null ? undefined : this.check?.(change.key, change.value);
      return problem === undefined ? [] : [{ field: `settings[${index}].value`, ...problem }];
    });
  }

  /** Changes all or nothing: the refusal, or `undefined` when it is done. */
  async change(request: Request): Promise<Response | undefined> {
    const { settings: changes } = await request.json() as { settings: Change[] };
    const errors = this.fieldErrors(changes);
    if (errors.length > 0) {
      return problemResponse(400, 'VALIDATION_FAILED', 'Invalid input.', { errors });
    }
    // each conflicting entry is named (M1-B0 (9)); absent secrets are no change and never conflict
    const conflicts = changes.flatMap((change, index) => ('value' in change
      && change.version !== this.find(change.key)?.version
      ? [{ field: `settings[${index}].version`, code: 'CONCURRENT_MODIFICATION', message: 'Changed meanwhile.' }]
      : []));
    if (conflicts.length > 0) {
      return problemResponse(409, 'CONCURRENT_MODIFICATION', 'Changed meanwhile.', { errors: conflicts });
    }
    const written = changes.filter((change) => 'value' in change);
    const led = this.ledElsewhere(written).filter(({ secret }) => !written.some(({ key }) => key === secret.key));
    const bound = led.filter(({ secret }) => secret.stored).flatMap(({ by }) => by);
    if (bound.length > 0) {
      return problemResponse(400, 'VALIDATION_FAILED', 'Invalid input.', { errors: changes.flatMap(({ key }, index) =>
        (bound.includes(key) ? [{ field: `settings[${index}].value`, code: 'STORED_SECRET_BOUND',
          message: answerText(request, 'server.validation.STORED_SECRET_BOUND') }] : [])) });
    }
    written.forEach(({ key, value }) => this.write(key, value));
    led.forEach(({ secret }) => this.write(secret.key, null)); // only its version is raised
    return undefined;
  }
}

function bodiesOf(server: FakeServer, path: string): Promise<unknown[]> {
  return Promise.all(server.requestsTo('PUT', path).map((request) => request.clone().json() as Promise<unknown>));
}

/** Installs the endpoints on the fake server; the settings live in `server.settings` (read by the preferences too). */
export function installSettingsServer(server: FakeServer, settings: SettingResponse[],
  options: { check?: ValueCheck; systemInfo?: SystemInfoResponse;
    destinations?: Readonly<Record<string, readonly string[]>> } = {}): SettingsServer {
  server.settings = settings.map(stripSecret);
  const rows = new SettingRows(server, options.check, options.destinations ?? {});
  server.on('GET', '/api/v1/settings', () => jsonResponse(server.settingsForCaller()));
  server.on('PUT', '/api/v1/settings', async (request) =>
    await rows.change(request) ?? jsonResponse(server.settingsForCaller()));
  server.on('GET', '/api/v1/system/info', () => jsonResponse(options.systemInfo ?? SYSTEM_INFO));
  return {
    secrets: rows.secrets,
    changeElsewhere: (key, value) => rows.write(key, value),
    putBodies: () => bodiesOf(server, '/api/v1/settings'),
  };
}

/** `GET`/`PUT /me/settings`: the signed-in user's own settings (W23.5). */
export function installOwnSettingsServer(server: FakeServer, settings: SettingResponse[]):
  Pick<SettingsServer, 'changeElsewhere' | 'putBodies'> {
  const own = { settings };
  const rows = new SettingRows(own, undefined, {});
  server.on('GET', '/api/v1/me/settings', () => jsonResponse(own.settings));
  server.on('PUT', '/api/v1/me/settings', async (request) => await rows.change(request) ?? jsonResponse(own.settings));
  return {
    changeElsewhere: (key, value) => rows.write(key, value),
    putBodies: () => bodiesOf(server, '/api/v1/me/settings'),
  };
}
