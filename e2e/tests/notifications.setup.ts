import { DAILY_MAIL_TIME, MAIL_SENDER, NotificationSettings } from '../support/mail';
import { expect, test as setup } from '../support/test';

/**
 * What an administrator sets once so that mails go out (FM-N-4): a sender. The mail server is the catcher of the stack,
 * given by the environment (deploy/docker-compose.e2e.yml); no test changes any of this. Who gets mails is up to the
 * tests (fixture `mailRecipients`); at the beginning no user of a test does.
 */
setup('Q-QA-5 FM-N-2 FM-N-4: mails go to the mail catcher of the stack, "to chill" at once', async ({
  administrator, mailRecipients,
}) => {
  await mailRecipients.removeLeftBehind(); // of runs that were killed: nobody reads their mails

  const settings = new NotificationSettings(administrator);
  await settings.set({ 'notifications.senderAddress': MAIL_SENDER, 'notifications.dailyMailTime': DAILY_MAIL_TIME });
  const values = await settings.values();
  expect(Object.fromEntries(values)).toMatchObject({
    'notifications.smtpHost': 'mailpit',
    'notifications.smtpPort': 1025,
    'notifications.smtpSecurity': 'NONE',
    'notifications.senderAddress': MAIL_SENDER,
    'notifications.dailyMailTime': DAILY_MAIL_TIME,
    'notifications.toChillAtOnce': true,
  });
});
