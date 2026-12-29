import { describe, expect, it } from 'vitest';
import type { SettingResponse } from '@/api';
import { FakeServer, testUser } from '@/test/fakeServer';
import { installNotificationSettings, installTestMail, ownSettings, TEST_MAIL_PATH } from './notificationSettings';
import { installOwnSettingsServer } from './settingsServer';

/** The fakes of the settings and of the test mail answer like `SettingsAdministration` and `TestMailService`. */
const HOST = 'notifications.smtpHost';
const PASSWORD = 'notifications.smtpPassword';
const SENDER = 'notifications.senderAddress';
const ADMIN = testUser({ email: 'alex@example.org', permissions: ['SETTINGS_ADMIN'] });

function start(overrides: Record<string, Partial<SettingResponse>> = {}, user = ADMIN) {
  const server = new FakeServer();
  server.user = user;
  const settings = installNotificationSettings(server, overrides);
  installTestMail(server);
  const put = (...changes: object[]) => server.fetch(new Request('http://localhost/api/v1/settings',
    { method: 'PUT', body: JSON.stringify({ settings: changes }) }));
  const versionOf = (key: string) => server.settings.find((setting) => setting.key === key)?.version;
  return { server, settings, put, versionOf };
}

async function testMail(server: FakeServer): Promise<unknown[]> {
  const response = await server.fetch(new Request(`http://localhost${TEST_MAIL_PATH}`, { method: 'POST' }));
  const { code, address } = await response.json() as { code?: string; address?: string };
  return [response.status, code ?? address];
}

describe('fake of the settings (FM-SET, API-C-6)', () => {
  it('API-C-6: an unchanged value writes nothing, a changed one raises the version', async () => {
    const { put, versionOf } = start({ [HOST]: { value: 'a.example.org', stored: true, version: 3 } });
    expect((await put({ key: HOST, value: 'a.example.org', version: 3 })).status).toBe(200);
    expect(versionOf(HOST)).toBe(3);
    await put({ key: SENDER, value: null });
    expect(versionOf(SENDER)).toBeUndefined();
    await put({ key: HOST, value: 'b.example.org', version: 3 });
    expect(versionOf(HOST)).toBe(4);
  });

  it('D56 (b): a changed destination raises the version of the password, whoever changes it', async () => {
    const { settings, put, versionOf } = start({ [PASSWORD]: { stored: true, version: 2 } });
    settings.changeElsewhere(HOST, 'a.example.org');
    expect(versionOf(PASSWORD)).toBe(3);
    settings.changeElsewhere(HOST, 'a.example.org');
    expect(versionOf(PASSWORD)).toBe(3);
    await put({ key: HOST, value: 'b.example.org', version: 0 }, { key: PASSWORD, value: 'new', version: 3 });
    expect(versionOf(PASSWORD)).toBe(4);
  });

  it('D56 (b): without a stored password its row is created by the change', async () => {
    const { put, versionOf } = start();
    await put({ key: HOST, value: 'a.example.org' });
    expect(versionOf(PASSWORD)).toBe(0);
  });

  it('D56 (b), Q-SEC-9: only the password names what it is bound to, in both answers', async () => {
    const { server, put } = start();
    const read = await server.fetch(new Request('http://localhost/api/v1/settings'));
    for (const answer of [read, await put({ key: SENDER, value: 'a@example.org' })]) {
      const settings = await answer.json() as SettingResponse[];
      expect(settings.filter(({ destinationKeys }) => destinationKeys !== undefined)
        .map(({ key, destinationKeys }) => [key, destinationKeys]))
        .toEqual([[PASSWORD, [HOST, 'notifications.smtpPort', 'notifications.smtpSecurity']]]);
    }
  });

  it('D56 (b): a stored password without a new value refuses another destination, at the destination', async () => {
    const { put, versionOf } = start({ [PASSWORD]: { stored: true, version: 2 } });
    const refused = await put({ key: SENDER, value: 'a@example.org' }, { key: HOST, value: 'a.example.org' });
    expect(refused.status).toBe(400);
    expect(await refused.json()).toMatchObject({ errors: [{ field: 'settings[1].value', code: 'STORED_SECRET_BOUND' }] });
    expect(versionOf(SENDER)).toBeUndefined();
  });

  it('Q-SEC-7: a setting the user may not change is 403, and nothing is written', async () => {
    const { server, put, versionOf } = start();
    server.lockedSettings.add(SENDER);
    expect((await put({ key: HOST, value: 'a.example.org' }, { key: SENDER, value: 'a@example.org' })).status).toBe(403);
    expect(versionOf(HOST)).toBeUndefined();
    server.user = testUser();
    expect((await put({ key: HOST, value: 'a.example.org' })).status).toBe(403);
  });

  it('W23.5: everybody changes the own settings', async () => {
    const { server } = start({}, testUser());
    installOwnSettingsServer(server, ownSettings());
    const response = await server.fetch(new Request('http://localhost/api/v1/me/settings', { method: 'PUT',
      body: JSON.stringify({ settings: [{ key: 'user.unsubscribedNotifications', value: ['EXPIRED'] }] }) }));
    expect(response.status).toBe(200);
  });
});

describe('fake of the test mail (W23.2)', () => {
  const HOST_SET = { [HOST]: { value: 'smtp.example.org', stored: true, version: 0 } };
  const SENDER_SET = { [SENDER]: { value: 'grocman@example.org', stored: true, version: 0 } };

  it('W23.2: needs SETTINGS_ADMIN, an address, a server and a sender, in this order', async () => {
    const CONFIGURED = { ...HOST_SET, ...SENDER_SET };
    expect(await testMail(start(CONFIGURED, testUser({ email: 'alex@example.org' })).server)).toEqual([403, 'FORBIDDEN']);
    expect(await testMail(start({}, testUser({ permissions: ['SETTINGS_ADMIN'] })).server))
      .toEqual([422, 'MAIL_ADDRESS_MISSING']);
    expect(await testMail(start(HOST_SET).server)).toEqual([422, 'MAIL_NOT_CONFIGURED']);
    expect(await testMail(start(SENDER_SET).server)).toEqual([422, 'MAIL_NOT_CONFIGURED']);
    expect(await testMail(start(CONFIGURED).server)).toEqual([200, 'alex@example.org']);
  });
});
