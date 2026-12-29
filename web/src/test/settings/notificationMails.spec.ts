import { describe, expect, it } from 'vitest';
import type { DailyMailPreviewResponse, MailReachResponse, MeResponse, SettingResponse } from '@/api';
import { FakeServer, testUser } from '@/test/fakeServer';
import { user } from '@/test/usersServer';
import {
  DAILY_MAIL_PREVIEW, installDailyMailPreview, installMailRecipients, installMyMails, MAIL_RECIPIENTS, MY_MAILS,
} from './notificationMails';
import { installNotificationSettings, ownSettings } from './notificationSettings';
import { installOwnSettingsServer } from './settingsServer';

/** The fakes answer like the backend (MailRecipientsIT, NotificationMailsIT.preview_…). */
const ADMIN = testUser({ email: 'alex@example.org', permissions: ['SETTINGS_ADMIN'] });
const MAIL = { language: 'en', subject: 'GrocMan', paragraphs: [['Expired:', 'Milk']] };
const setting = (value: SettingResponse['value']): Partial<SettingResponse> => ({ value, stored: true, version: 0 });
const MAILED = { 'notifications.mailRecipients': setting('2,1') };
const SERVER = { 'notifications.smtpHost': setting('smtp.example.org'), 'notifications.senderAddress': setting('g@example.org') };
const READY = { ...MAILED, ...SERVER };
const UI_ONLY = Object.fromEntries(['toChill', 'expiring', 'expired'].map((event) =>
  [`notifications.${event}Channels`, setting(['UI'])]));

function start(overrides: Record<string, Partial<SettingResponse>> = {}, me: MeResponse = ADMIN, unsubscribed: string[] = [],
  mail: typeof MAIL | null = MAIL): FakeServer {
  const server = new FakeServer();
  server.user = me;
  installNotificationSettings(server, overrides);
  installOwnSettingsServer(server, ownSettings(setting(unsubscribed)));
  installMyMails(server);
  installDailyMailPreview(server, mail ?? undefined);
  installMailRecipients(server, () => [user(5, 'b', { displayName: 'B' }), user(4, 'b2', { displayName: 'B' }),
    user(3, 'a', { displayName: 'ä 2', active: false }), user(2, 'a1', { displayName: 'A 1', email: undefined })]);
  return server;
}

const get = (server: FakeServer, path: string): Promise<Response> => server.fetch(new Request(`http://localhost${path}`));
const reach = async (server: FakeServer): Promise<string[]> => (await (await get(server, MY_MAILS)).json() as MailReachResponse[])
  .map(({ mailed, obstacle }) => (mailed ? 'mailed' : String(obstacle)));

describe('fake of who gets mails (W23.2, W23.5, FM-N-2)', () => {
  it('W23.5: names the first obstacle of each event', async () => {
    const all = (obstacle: string) => Array.from({ length: 5 }, () => obstacle);
    expect(await reach(start({}))).toEqual(all('NOT_A_RECIPIENT'));
    expect(await reach(start(MAILED, testUser()))).toEqual(all('ADDRESS_MISSING'));
    expect(await reach(start(MAILED))).toEqual([...all('NO_MAIL_SERVER').slice(2), 'EVENT_NOT_MAILED', 'EVENT_NOT_MAILED']);
    expect(await reach(start(READY, testUser({ email: 'alex@example.org' }), ['EXPIRED', 'BELOW_MIN'])))
      .toEqual(['mailed', 'mailed', 'UNSUBSCRIBED', 'EVENT_NOT_MAILED', 'EVENT_NOT_MAILED']);
    expect((await reach(start(READY, testUser({ email: 'jörg@example.org' }))))[2]).toBe('ADDRESS_INVALID');
  });

  const NOTHING: Partial<DailyMailPreviewResponse> = { wouldBeSent: false };
  it.each<[string, FakeServer, Partial<DailyMailPreviewResponse>]>([
    ['would be sent', start(READY), { wouldBeSent: true, mail: MAIL }],
    ['one event left', start(READY, ADMIN, ['TO_CHILL', 'EXPIRED']), { wouldBeSent: true, mail: MAIL }],
    ['nothing to say', start(READY, ADMIN, [], null), NOTHING],
    ['no recipient', start(SERVER), { ...NOTHING, obstacle: 'NOT_A_RECIPIENT' }],
    ['no address', start(READY, testUser({ permissions: ['SETTINGS_ADMIN'] })), { ...NOTHING, obstacle: 'ADDRESS_MISSING' }],
    ['no event', start({ ...READY, ...UI_ONLY }), { ...NOTHING, obstacle: 'EVENT_NOT_MAILED' }],
    ['unsubscribed', start(READY, ADMIN, ['TO_CHILL', 'EXPIRING', 'EXPIRED']), { ...NOTHING, obstacle: 'UNSUBSCRIBED' }],
    ['no server', start(MAILED), { ...NOTHING, obstacle: 'NO_MAIL_SERVER', mail: MAIL }],
    ['invalid address', start(READY, { ...ADMIN, email: 'jörg@example.org' }), { ...NOTHING, obstacle: 'ADDRESS_INVALID', mail: MAIL }],
  ])('W23.2: preview, %s', async (_case, server, expected) => {
    expect(await (await get(server, DAILY_MAIL_PREVIEW)).json()).toEqual(expected);
  });

  it('W23.2: all users by name, those of one name by number, with neither address nor user name', async () => {
    expect(await (await get(start(), MAIL_RECIPIENTS)).json()).toEqual([
      { id: 2, name: 'A 1', active: true, hasAddress: false }, { id: 3, name: 'ä 2', active: false, hasAddress: true },
      { id: 4, name: 'B', active: true, hasAddress: true }, { id: 5, name: 'B', active: true, hasAddress: true }]);
  });

  it('Q-SEC-5: choices and preview need SETTINGS_ADMIN, the own mails nothing', async () => {
    const server = start(READY, testUser({ permissions: ['USER_ADMIN'] }));
    expect(await Promise.all([MAIL_RECIPIENTS, DAILY_MAIL_PREVIEW, MY_MAILS].map(async (path) => (await get(server, path)).status)))
      .toEqual([403, 403, 200]);
  });
});
