import type { SettingResponse } from '@/api';
import { jsonResponse, problemResponse, type FakeServer } from '../fakeServer';
import { answerText, installSettingsServer, type SettingsServer, type ValueCheck } from './settingsServer';

/** Test support only: the settings of notifications and of the stock as the backend declares them, and the test mail. */
type Overrides = Record<string, Partial<SettingResponse>>;

const COMMON = { secret: false, stored: false, changeable: true } as const;
const CHANNELS = ['UI', 'EMAIL', 'APP'];
export const EVENTS = ['TO_CHILL', 'EXPIRING', 'EXPIRED', 'BELOW_MIN', 'UNMAPPED_INGREDIENTS'];

function channels(key: string, ...defaultValue: string[]): SettingResponse {
  return { ...COMMON, key, type: 'ENUM_SET', enumName: 'NotificationChannel', allowedValues: CHANNELS, defaultValue };
}

function whole(key: string, defaultValue: number): SettingResponse {
  return { ...COMMON, key, type: 'INTEGER', defaultValue };
}

function withOverrides(settings: SettingResponse[], overrides: Overrides): SettingResponse[] {
  return settings.map((setting) => ({ ...setting, ...overrides[setting.key] }))
    .toSorted((left, right) => left.key.localeCompare(right.key));
}

/** NotificationSettings: without a mail server in the environment, its host is empty. */
export function notificationSettings(overrides: Overrides = {}): SettingResponse[] {
  return withOverrides([
    { ...COMMON, key: 'notifications.smtpHost', type: 'TEXT', defaultValue: '' },
    whole('notifications.smtpPort', 587),
    { ...COMMON, key: 'notifications.smtpSecurity', type: 'ENUM', enumName: 'SmtpSecurity',
      allowedValues: ['NONE', 'STARTTLS', 'TLS'], defaultValue: 'STARTTLS' },
    { ...COMMON, key: 'notifications.smtpUsername', type: 'TEXT', defaultValue: '' },
    { ...COMMON, key: 'notifications.smtpPassword', type: 'SECRET', secret: true },
    { ...COMMON, key: 'notifications.senderAddress', type: 'TEXT', defaultValue: '' },
    { ...COMMON, key: 'notifications.senderName', type: 'TEXT', defaultValue: 'GrocMan' },
    { ...COMMON, key: 'notifications.dailyMailTime', type: 'TIME_OF_DAY', defaultValue: '07:00' },
    { ...COMMON, key: 'notifications.toChillAtOnce', type: 'BOOLEAN', defaultValue: true },
    { ...COMMON, key: 'notifications.mailRecipients', type: 'TEXT', defaultValue: '' },
    channels('notifications.toChillChannels', 'UI', 'EMAIL', 'APP'),
    channels('notifications.expiringChannels', 'UI', 'EMAIL', 'APP'),
    channels('notifications.expiredChannels', 'UI', 'EMAIL'),
    channels('notifications.belowMinChannels', 'UI'),
    channels('notifications.unmappedIngredientsChannels', 'UI'),
  ], overrides);
}

/** StatusSettings and ProductSettings. */
export function stockSettings(overrides: Overrides = {}): SettingResponse[] {
  return withOverrides([whole('stock.bestBeforeLeadDays', 5), whole('stock.useByLeadDays', 2),
    whole('stock.chillLeadDays', 2), whole('stock.defaultUnitId', 0), whole('stock.defaultLocationId', 0)], overrides);
}

/** What a user has unsubscribed from; the colour scheme is among the own settings too. */
export function ownSettings(unsubscribed: Partial<SettingResponse> = {}): SettingResponse[] {
  return [
    { ...COMMON, key: 'user.colorScheme', type: 'ENUM', enumName: 'ColorScheme', allowedValues: ['LIGHT', 'DARK', 'SYSTEM'] },
    { ...COMMON, key: 'user.unsubscribedNotifications', type: 'ENUM_SET', enumName: 'NotificationType',
      allowedValues: EVENTS, defaultValue: [], ...unsubscribed },
  ];
}

/** The settings with the password bound to host, port and security (D56 (b)). */
export function installNotificationSettings(server: FakeServer, overrides: Overrides = {}, check?: ValueCheck):
  SettingsServer {
  return installSettingsServer(server, notificationSettings(overrides), { check, destinations: {
    'notifications.smtpPassword': ['notifications.smtpHost', 'notifications.smtpPort', 'notifications.smtpSecurity'] } });
}

export const TEST_MAIL_PATH = '/api/v1/notifications/test-mail';

/** Every reason why a test mail fails (the contract names them). */
export const MAIL_FAILURES = [
  'MAIL_NOT_CONFIGURED', 'MAIL_ADDRESS_MISSING', 'MAIL_SERVER_UNREACHABLE', 'MAIL_ENCRYPTION_FAILED',
  'MAIL_AUTHENTICATION_FAILED', 'MAIL_SENDER_REFUSED', 'MAIL_RECIPIENT_REFUSED', 'MAIL_TEMPORARILY_REFUSED',
  'MAIL_TIMEOUT', 'MAIL_NOT_SENT',
] as const;

/** `POST /notifications/test-mail`: sent to the signed-in user, or refused with `failure`. */
export function installTestMail(server: FakeServer, failure?: (typeof MAIL_FAILURES)[number]): void {
  server.on('POST', TEST_MAIL_PATH, (request) => (failure === undefined
    ? jsonResponse({ address: server.user?.email ?? 'alex@example.org' })
    : problemResponse(422, failure, answerText(request, `server.error.${failure}`))));
}
