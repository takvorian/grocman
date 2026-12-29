import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import type { MailReachResponse, MeResponse, SettingResponse } from '@/api';
import { reportedMissingKeys } from '@/shared/i18n';
import { renderApp, settle } from '@/test/app';
import { ANNOUNCEMENT_DELAY_MS } from '@/shared/ui/announcer';
import { onPage, pageBecomes } from '@/test/events';
import { jsonResponse, problemResponse, testUser, type FakeServer } from '@/test/fakeServer';
import { switchLanguage } from '@/test/languageSwitch';
import { holdAnswers, type User } from '@/test/pageActions';
import { installNotificationSettings, ownSettings } from '@/test/settings/notificationSettings';
import { installMyMails, MY_MAILS } from '@/test/settings/notificationMails';
import { installOwnSettingsServer, type SettingsServer } from '@/test/settings/settingsServer';
import { installTokenEndpoints } from '@/test/usersServer';

const KEY = 'user.unsubscribedNotifications';
const ME = testUser({ email: 'alex@example.org' });
const MAIL_SERVER = {
  'notifications.smtpHost': { value: 'smtp.example.org', stored: true },
  'notifications.senderAddress': { value: 'grocman@example.org', stored: true },
};

async function open({ me = ME, unsubscribed, recipients = '1', mailServer = MAIL_SERVER, before }: { me?: MeResponse;
  unsubscribed?: Partial<SettingResponse>; recipients?: string; mailServer?: Record<string, Partial<SettingResponse>>; before?: (server: FakeServer) => void } = {}) {
  let own: Pick<SettingsServer, 'changeElsewhere' | 'putBodies'> | undefined;
  const app = await renderApp('/profile', { user: me, before: (server) => {
    installTokenEndpoints(server, /^\/api\/v1\/me\/tokens$/, /^\/api\/v1\/me\/tokens\/(\d+)$/, new Map());
    installNotificationSettings(server, { ...mailServer, 'notifications.mailRecipients': { value: recipients, stored: true } });
    own = installOwnSettingsServer(server, ownSettings(unsubscribed));
    installMyMails(server);
    before?.(server);
  } });
  await onPage(() => screen.queryByRole('group', { name: 'Notify me about' }));
  return { ...app, own: own as Pick<SettingsServer, 'changeElsewhere' | 'putBodies'>, user: userEvent.setup() };
}

const section = () => within(screen.getByRole('region', { name: 'Notifications' }));
const wanted = () => section().getAllByRole('checkbox').filter((entry) => (entry as HTMLInputElement).checked)
  .map((entry) => entry.closest('label')?.textContent.trim());

const mails = () => within(screen.getByRole('region', { name: 'Mails to you' }));
/** Event and what is said of its mails. */
const said = (): string[][] => mails().queryAllByRole('term').map((term) =>
  [term.textContent.trim(), term.nextElementSibling?.textContent.trim() ?? '']);
/** What a screen reader is told of a change. */
const announced = (): string => mails().getAllByRole('status', { hidden: true })
  .find((region) => region.matches('.visually-hidden'))?.textContent ?? '';
const CHANGED = 'The information about mails to you has changed.';
const CHECKING_AGAIN = 'It is being checked again which mails are sent to you. Until then you see how it was before your change.';
const mailsShown = () => pageBecomes(() => expect(said()).toHaveLength(5));

async function save(user: User): Promise<void> {
  await user.click(section().getByRole('button', { name: 'Save' }));
  await settle();
}

describe('profile: notifications (W23.5, FM-N-2)', () => {
  it('W23.5, D56 (e): asks what is wanted and stores what is not', async () => {
    const { own, user } = await open({ unsubscribed: { value: ['EXPIRED'], stored: true, version: 2 } });
    expect(wanted()).toEqual(['To chill', 'Expiring soon', 'Below minimum stock', 'Ingredients without product']);
    expect(section().getByText(/^This applies everywhere: in the web app, by e-mail and in the Android app/))
      .toBeInTheDocument();
    await user.click(section().getByRole('checkbox', { name: 'To chill' }));
    await user.click(section().getByRole('checkbox', { name: 'Expired' }));
    await user.click(section().getByRole('checkbox', { name: 'Below minimum stock' }));
    await save(user);
    expect(await own.putBodies()).toEqual([{ settings: [{ key: KEY, value: ['TO_CHILL', 'BELOW_MIN'], version: 2 }] }]);
    expect(section().getByText('The settings have been saved.')).toBeInTheDocument();
    expect(wanted()).toEqual(['Expiring soon', 'Expired', 'Ingredients without product']);
    expect(reportedMissingKeys()).toEqual(new Set());
  });

  it('W23.5: by default everything is wanted; a choice can be reset to that', async () => {
    const { own, user } = await open({ unsubscribed: { value: ['EXPIRED'], stored: true, version: 0 } });
    await user.click(section().getByRole('button', { name: 'Reset to default: Notify me about' }));
    expect(wanted()).toHaveLength(5);
    expect(section().getByRole('checkbox', { name: 'To chill' })).toHaveFocus();
    await save(user);
    expect(await own.putBodies()).toEqual([{ settings: [{ key: KEY, value: null, version: 0 }] }]);
  });

  it('API-C-6: changed in another browser meanwhile: the current choice with the reason', async () => {
    const { own, user } = await open();
    await user.click(section().getByRole('checkbox', { name: 'To chill' }));
    own.changeElsewhere(KEY, ['EXPIRING']);
    await save(user);
    expect(section().getByText(/^Someone else changed this setting meanwhile/)).toBeInTheDocument();
    expect(wanted()).toEqual(['To chill', 'Expired', 'Below minimum stock', 'Ingredients without product']);
    expect(section().getByRole('checkbox', { name: 'To chill' })).toHaveFocus();
  });

  it('W00.7: leaving with an unsaved choice asks', async () => {
    const { user, router } = await open();
    await user.click(section().getByRole('checkbox', { name: 'Expired' }));
    void router.push('/');
    await user.click(await screen.findByRole('button', { name: 'Keep editing' }));
    expect(router.currentRoute.value.name).toBe('profile');
  });

  it('Q-I18N-3: follows a language switch and keeps the choice', async () => {
    const { user, server } = await open();
    await user.click(section().getByRole('checkbox', { name: 'Expired' }));
    await switchLanguage(server, user, 'Deutsch', within(screen.getAllByRole('banner')[0] as HTMLElement));
    const german = await onPage(() => screen.queryByRole('group', { name: 'Benachrichtigen Sie mich über' }));
    expect(within(german).getByRole('checkbox', { name: 'Abgelaufen' })).not.toBeChecked();
  });

  it('W23.5: a failure of reading the own settings leaves the rest of the profile', async () => {
    await renderApp('/profile', { user: ME, before: (server) => {
      installNotificationSettings(server);
      installMyMails(server);
      server.on('GET', '/api/v1/me/settings', () => problemResponse(500, 'INTERNAL', 'Broken.'));
    } });
    await onPage(() => screen.queryByRole('region', { name: 'Notifications' }));
    expect(await section().findByText('The settings could not be loaded.')).toBeInTheDocument();
    expect(section().getByRole('button', { name: 'Try again' })).toBeInTheDocument();
    expect(section().queryByRole('group')).toBeNull();
    expect(section().queryByRole('button', { name: 'Save' })).toBeNull();
    expect(screen.getByRole('region', { name: 'Personal data' })).toBeInTheDocument();
  });
});

describe('profile: which mails reach me (W23.5, FM-N-2, D69 (f))', () => {
  const SENT = 'Mails are sent to you';
  const NOT_MAILED = 'No mails are sent about this event';
  const NOTE = 'This is how it is with the settings as saved. If several things prevent a mail, only the first is named. '
    + 'Whether a mail that was sent arrives is not known here.';
  const ADDRESS_HINT = 'You can enter or change your e-mail address above under “Personal data”.';
  const RECIPIENT_HINT = 'An administrator chooses the recipients of mails in the settings under “Notifications”.';

  it('W23.5: says for each event whether it is mailed to the user, and else why, without any permission', async () => {
    const { server } = await open({ unsubscribed: { value: ['EXPIRED'], stored: true, version: 0 } });
    await mailsShown();
    expect(said()).toEqual([['To chill', SENT], ['Expiring soon', SENT], ['Expired', 'You have unsubscribed from this event'],
      ['Below minimum stock', NOT_MAILED], ['Ingredients without product', NOT_MAILED]]);
    expect(mails().getByText(NOTE)).toBeInTheDocument();
    expect(mails().queryByText(ADDRESS_HINT)).toBeNull();
    expect(mails().queryByText(RECIPIENT_HINT)).toBeNull();
    expect(server.requestsTo('GET', '/api/v1/settings')).toHaveLength(1); // that of the preferences
    expect(reportedMissingKeys()).toEqual(new Set());
  });

  it.each<[string, Parameters<typeof open>[0], string, string | undefined]>([
    ['NOT_A_RECIPIENT', { recipients: '11,2' }, 'Your user is not marked as a recipient of mails', RECIPIENT_HINT],
    ['ADDRESS_MISSING', { me: testUser() }, 'Your user has no e-mail address', ADDRESS_HINT],
    ['NO_MAIL_SERVER', { mailServer: {} }, 'Mail server or sender address are not set', undefined],
    ['ADDRESS_INVALID', { me: testUser({ email: 'jörg@example.org' }) }, 'No mail can be sent to your e-mail address', ADDRESS_HINT],
  ])('W23.5: %s is said in words, with what can be done about it', async (_obstacle, options, reason, hint) => {
    await open(options);
    await mailsShown();
    expect(said()[0]).toEqual(['To chill', reason]);
    expect([ADDRESS_HINT, RECIPIENT_HINT].filter((text) => mails().queryByText(text) !== null)).toEqual(hint === undefined ? [] : [hint]);
  });

  it('W23.5: USER_INACTIVE, which only a deactivation of this moment can cause, has its words too', async () => {
    await open({ before: (server) => server.on('GET', MY_MAILS, () => jsonResponse([
      { type: 'EXPIRED', mailed: false, obstacle: 'USER_INACTIVE' }] satisfies MailReachResponse[])) });
    await pageBecomes(() => expect(said()).toEqual([['Expired', 'Your user is not active']]));
  });

  it('W23.5: read again after the own choice was saved, not while it is only made', async () => {
    const { user, server } = await open();
    await mailsShown();
    await user.click(section().getByRole('checkbox', { name: 'To chill' }));
    expect(said()[0]).toEqual(['To chill', SENT]);
    await save(user);
    await pageBecomes(() => expect(said()[0]).toEqual(['To chill', 'You have unsubscribed from this event']));
    expect(server.requestsTo('GET', MY_MAILS)).toHaveLength(2);
  });

  it('W23.5: until the new answer is there the page says that the one shown is from before; the change is announced', async () => {
    const { user, server } = await open();
    await mailsShown();
    expect(announced()).toBe('');
    const gate = holdAnswers('GET', MY_MAILS);
    gate.before(server);
    await user.click(section().getByRole('checkbox', { name: 'To chill' }));
    await save(user);
    expect(await mails().findByText(CHECKING_AGAIN)).toBeInTheDocument();
    expect(said()[0]).toEqual(['To chill', SENT]);
    expect(announced()).toBe('');
    gate.open();
    await pageBecomes(() => expect(said()[0]).toEqual(['To chill', 'You have unsubscribed from this event']));
    expect(mails().queryByText(CHECKING_AGAIN)).toBeNull();
    await pageBecomes(() => expect(announced()).toBe(CHANGED));
  });

  it('W23.5: an answer that is the same as before is not announced', async () => {
    const { user, server } = await open({ recipients: '' });
    await mailsShown();
    await user.click(section().getByRole('checkbox', { name: 'To chill' }));
    await save(user);
    await pageBecomes(() => expect(server.requestsTo('GET', MY_MAILS)).toHaveLength(2));
    await pageBecomes(() => expect(mails().queryByText(CHECKING_AGAIN)).toBeNull());
    await new Promise((resolve) => setTimeout(resolve, 2 * ANNOUNCEMENT_DELAY_MS));
    expect(announced()).toBe('');
  });

  it('W23.5: read again after the own address was saved', async () => {
    const { user, server } = await open({ me: testUser(), before: (fake) => fake.on('PATCH', '/api/v1/me', async (request) => {
      const { email } = await request.json() as { email: string };
      fake.user = testUser({ email, version: 1 });
      return jsonResponse(fake.user);
    }) });
    await mailsShown();
    const personal = within(screen.getByRole('region', { name: 'Personal data' }));
    await user.type(personal.getByRole('textbox', { name: 'E-mail' }), 'alex@example.org');
    expect(server.requestsTo('GET', MY_MAILS)).toHaveLength(1);
    await user.click(personal.getByRole('button', { name: 'Save' }));
    await pageBecomes(() => expect(said()[0]).toEqual(['To chill', SENT]));
    expect(mails().queryByText(ADDRESS_HINT)).toBeNull();
    await pageBecomes(() => expect(announced()).toBe(CHANGED));
  });

  it('W23.5, W00.7: when it cannot be read the settings stay, and trying again shows it', async () => {
    let fails = true;
    const { user, notices } = await open({ before: (server) => {
      const answer = server.handlerFor('GET', MY_MAILS);
      server.on('GET', MY_MAILS, (request) => (fails ? problemResponse(500, 'INTERNAL', 'Broken.') : answer(request)));
    } });
    expect(await mails().findByText('It could not be checked which mails are sent to you.')).toBeInTheDocument();
    expect(said()).toEqual([]);
    expect(wanted()).toHaveLength(5);
    expect(notices.notices).toEqual([]);
    fails = false;
    await user.click(mails().getByRole('button', { name: 'Try again' }));
    await mailsShown();
    await pageBecomes(() => expect(mails().getByRole('heading', { name: 'Mails to you' })).toHaveFocus()); // Q-UX-1
  });

  it('W23.5: until it is known nothing is claimed', async () => {
    const held = holdAnswers('GET', MY_MAILS);
    await open({ before: held.before });
    expect(mails().getByText('It is being checked which mails are sent to you.')).toBeInTheDocument();
    expect(said()).toEqual([]);
    held.open();
    await mailsShown();
    expect(mails().queryByText('It is being checked which mails are sent to you.')).toBeNull();
  });

  it('Q-I18N-3: in German', async () => {
    const { user, server } = await open({ recipients: '' });
    await switchLanguage(server, user, 'Deutsch', within(screen.getAllByRole('banner')[0] as HTMLElement));
    const german = within(await onPage(() => screen.queryByRole('region', { name: 'E-Mails an Sie' })));
    expect(german.getAllByText('Ihr Benutzer ist nicht als Empfänger von E-Mails markiert')).toHaveLength(5);
    expect(german.getByText(/^Die Empfänger der E-Mails wählt die Administration/)).toBeInTheDocument();
  });
});
