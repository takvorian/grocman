import type { Locator } from '@playwright/test';
import { dateIn, daysAfter, daysAgo, mailDateIn } from '../support/formats';
import { MAIL_SENDER, type Mail } from '../support/mail';
import { Notifications } from '../support/notifications';
import { StockPage } from '../support/stockPage';
import { expect, test } from '../support/test';
import type { Language } from '../support/texts';
import { uniqueName } from '../support/unique';
import type { TestUser } from '../support/users';

const PERMISSIONS = ['STOCK_READ', 'STOCK_BOOK'] as const;

interface Notified {
  type: string;
  product?: { id: number };
}

test('Q-QA-5 W02.3 W00.5 FM-CH-2 FM-CH-4 FM-N-1 FM-N-2 FM-N-4: stock to be chilled is reported at the bell, on the '
  + 'start page and by mail in the language of each recipient, and moving it to the fridge settles it', async ({
  administrator, app, mailRecipients, mails, masterData, page, stock, texts, users,
}) => {
  const german = app.in('de');
  const { t } = german;
  const [reader, other] = await Promise.all([users.signedIn({ permissions: PERMISSIONS, language: 'de' }),
    users.create({ permissions: PERMISSIONS, language: 'en' })]);
  await mailRecipients.add(reader, other);
  const bottle = await masterData.unit('Bottle', 'COUNT');
  const [cellar, fridge] = await Promise.all([masterData.location('Cellar'), masterData.location('Fridge', 'COOLING')]);
  const chillDays = 200;
  const product = await masterData.product(uniqueName('Kefir'), bottle, {
    consumeLocationId: fridge.id, chillMode: 'DAYS_BEFORE_DUE', chillDays });
  const chillFrom = daysAgo(2);
  const purchasedOn = daysAgo(5);
  const dueDate = daysAfter(chillFrom, chillDays);
  const amount = 3;
  const entry = { amount, purchasedOn, dueDate };
  await stock.purchase(product, { ...entry, unit: bottle, location: cellar });

  /** The notifications follow a booking in a thread of their own (FM-N-1). */
  const reported = async (): Promise<string[]> => (await administrator.getAll<Notified>('/notifications'))
    .filter((notification) => notification.product?.id === product.id).map(({ type }) => type);
  await expect.poll(reported).toEqual(['TO_CHILL']);

  const notifications = new Notifications(german);
  const stockPage = new StockPage(german, 'de', product, bottle);
  const onStartPage = notifications.about(product, notifications.onStartPage);
  const atBell = notifications.about(product, notifications.atBell);
  const move = t('web.notifications.ofProduct', [t('web.notifications.moveTo', [fridge.name]), product.name]);

  async function expectToChill(notification: Locator): Promise<void> {
    await expect(notification).toHaveCount(1);
    for (const shown of [t('common.enum.NotificationType.TO_CHILL'),
      t('web.notifications.entry', [stockPage.amount(amount), cellar.name]),
      t('web.notifications.toChill', [dateIn('de', chillFrom)])]) {
      await expect(notification.getByText(shown, { exact: true })).toBeVisible();
    }
    await expect(notification.getByRole('button', { name: move, exact: true })).toBeVisible();
  }

  await test.step('it is on the start page and at the bell (W02.3, W00.5)', async () => {
    await page.goto('/');
    await expectToChill(onStartPage);
    await notifications.openBell();
    await expectToChill(atBell);
  });

  /** The mails that name the product. */
  const mailsAbout = async (user: TestUser): Promise<Mail[]> => (await mails.mailsTo(user))
    .filter(({ lines }) => lines.some((line) => line.includes(product.name)));

  async function expectMail(user: TestUser, language: Language): Promise<void> {
    await expect.poll(async () => (await mailsAbout(user)).length).toBe(1);
    const text = texts.in(language);
    const chilled = text('server.mail.notifications.stock',
      [product.name, amount, bottle.abbreviation, cellar.name]);
    const [mail] = await mailsAbout(user);
    expect(mail).toMatchObject({ from: MAIL_SENDER, to: [user.email],
      subject: text('server.mail.notifications.subjectToChill') });
    expect(mail?.lines).toEqual(expect.arrayContaining([
      text('server.mail.notifications.heading', [text('common.enum.NotificationType.TO_CHILL')]),
      text('server.mail.notifications.toChillAt', [chilled, mailDateIn(language, chillFrom), fridge.name]),
      text('server.mail.notifications.reason')]));
  }

  await test.step('each recipient gets a mail in the own language (FM-N-2, FM-N-4)', async () => {
    await expectMail(reader, 'de');
    await expectMail(other, 'en');
  });

  await test.step('the quick action at the bell moves it to the fridge (FM-CH-4)', async () => {
    await atBell.getByRole('button', { name: move, exact: true }).click();
    await expect(page.getByRole('status').filter({ hasText: t('web.booking.done.transfer',
      [stockPage.subject(amount)]) })).toBeVisible();
  });

  await test.step('it is settled in both places, and the entry is in the fridge (FM-N-1)', async () => {
    await expect(notifications.atBell).toBeVisible(); // the panel stays open: nothing took the focus
    await expect(atBell).toHaveCount(0);
    await expect(onStartPage).toHaveCount(0);
    await expect.poll(reported).toEqual([]);
    await stockPage.open();
    await stockPage.expectEntries([{ ...entry, location: fridge, isChilled: true }]);
    expect(await Promise.all([reader, other].map(mailsAbout))).toMatchObject([{ length: 1 }, { length: 1 }]);
  });
});
