import type {
  DailyMailPreviewResponse, MailReachResponse, MailRecipientResponse, Permission, SettingResponse, UserResponse,
} from '@/api';
import { jsonResponse, TEST_ORIGIN, type FakeServer } from '../fakeServer';
import { problem } from '../masterData/masterDataServer';
import { comparisonKey } from '@/shared/list';
import { EVENTS } from './notificationSettings';

/**
 * Test support only: who gets mails, as NotificationRecipients judges it by the settings of `server`, the own settings and
 * the signed-in user. Installed after both settings servers. Not as there: a user is always active, and an address is valid when it is plain ASCII.
 */
const OWN_SETTINGS = '/api/v1/me/settings';
export const MY_MAILS = '/api/v1/me/notification-mails';
export const MAIL_RECIPIENTS = '/api/v1/notifications/mail-recipients';
export const DAILY_MAIL_PREVIEW = '/api/v1/notifications/daily-mail-preview';

type Mail = NonNullable<DailyMailPreviewResponse['mail']>;
type Obstacle = NonNullable<MailReachResponse['obstacle']>;
/** As MailObstacle orders them: the later one stands nearer to a mail. */
const ORDER: readonly Obstacle[] = ['USER_INACTIVE', 'NOT_A_RECIPIENT', 'ADDRESS_MISSING', 'EVENT_NOT_MAILED', 'UNSUBSCRIBED',
  'NO_MAIL_SERVER', 'ADDRESS_INVALID'];
/** Only the sending would fail: what the mail would say is known. */
const ONLY_SENDING: readonly Obstacle[] = ['NO_MAIL_SERVER', 'ADDRESS_INVALID'];
const CHANNELS: Record<string, string> = { TO_CHILL: 'toChill', EXPIRING: 'expiring', EXPIRED: 'expired', BELOW_MIN: 'belowMin',
  UNMAPPED_INGREDIENTS: 'unmappedIngredients' };
const PLAIN_ADDRESS = /^[!-~]+@[!-~]+$/;

const valueOf = (settings: readonly SettingResponse[], key: string): SettingResponse['value'] => {
  const setting = settings.find((candidate) => candidate.key === key);
  return setting?.value ?? setting?.defaultValue;
};

type OwnSettings = () => Promise<SettingResponse[]>;
/** The own settings as they are served when a fake is installed: a later handler that fails is none of its business. */
function ownSettingsOf(server: FakeServer): OwnSettings {
  const answer = server.handlerFor('GET', OWN_SETTINGS);
  return async () => await (await answer(new Request(`${TEST_ORIGIN}${OWN_SETTINGS}`))).json() as SettingResponse[];
}

async function reachOf(server: FakeServer, ownSettings: OwnSettings): Promise<MailReachResponse[]> {
  const own = await ownSettings();
  const setting = (name: string): SettingResponse['value'] => valueOf(server.settings, `notifications.${name}`);
  const unsubscribed = (valueOf(own, 'user.unsubscribedNotifications') ?? []) as string[];
  const recipients = String(setting('mailRecipients') ?? '').split(',');
  const { id, email } = server.user ?? {};
  return EVENTS.map((type): MailReachResponse => {
    const inTheWay: [Obstacle, boolean][] = [
      ['NOT_A_RECIPIENT', !recipients.includes(String(id))],
      ['ADDRESS_MISSING', email === undefined],
      ['EVENT_NOT_MAILED', !(setting(`${CHANNELS[type]}Channels`) as string[]).includes('EMAIL')],
      ['UNSUBSCRIBED', unsubscribed.includes(type)],
      ['NO_MAIL_SERVER', setting('smtpHost') === '' || setting('senderAddress') === ''],
      ['ADDRESS_INVALID', !PLAIN_ADDRESS.test(email ?? '')]];
    const obstacle = inTheWay.find(([, holds]) => holds)?.[0];
    return { type: type as MailReachResponse['type'], mailed: obstacle === undefined, ...(obstacle === undefined ? {} : { obstacle }) };
  });
}

const refused = (server: FakeServer, permission: Permission): Response | undefined =>
  (server.user?.permissions.includes(permission) === true ? undefined : problem(403, 'FORBIDDEN'));

/** `GET /me/notification-mails`: for everybody signed in. */
export function installMyMails(server: FakeServer): void {
  const ownSettings = ownSettingsOf(server);
  server.on('GET', MY_MAILS, async () => jsonResponse(await reachOf(server, ownSettings)));
}

/** `GET /notifications/daily-mail-preview` with SETTINGS_ADMIN; `mail`: what there is to say to who gets mails, if anything. */
export function installDailyMailPreview(server: FakeServer, mail?: Mail): void {
  const ownSettings = ownSettingsOf(server);
  server.on('GET', DAILY_MAIL_PREVIEW, async () => {
    const refusal = refused(server, 'SETTINGS_ADMIN');
    if (refusal !== undefined) {
      return refusal;
    }
    const obstacles = (await reachOf(server, ownSettings)).map(({ obstacle }) => obstacle);
    // DailyMailPreviewService: only what holds for all events is named, and of those the one nearest to a mail
    const common = obstacles.includes(undefined) ? undefined
      : ORDER.toReversed().find((obstacle) => obstacles.includes(obstacle));
    const isMeant = obstacles.some((obstacle) => obstacle === undefined || ONLY_SENDING.includes(obstacle));
    const said = isMeant ? mail : undefined;
    return jsonResponse({ wouldBeSent: common === undefined && said !== undefined,
      ...(common === undefined ? {} : { obstacle: common }), ...(said === undefined ? {} : { mail: said }),
    } satisfies DailyMailPreviewResponse);
  });
}

/** `GET /notifications/mail-recipients` with SETTINGS_ADMIN: all users, by name and then number, without address or user name. */
export function installMailRecipients(server: FakeServer, users: () => readonly UserResponse[]): void {
  server.on('GET', MAIL_RECIPIENTS, () => refused(server, 'SETTINGS_ADMIN') ?? jsonResponse(users()
    .map(({ id, displayName, active, email }): MailRecipientResponse => ({ id, name: displayName, active, hasAddress: email !== undefined }))
    .toSorted((left, right) => {
      const [a, b] = [comparisonKey(left.name), comparisonKey(right.name)];
      return a === b ? left.id - right.id : a < b ? -1 : 1;
    })));
}
