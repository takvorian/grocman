import type { Locator } from '@playwright/test';
import { NOTIFICATIONS_WAIT_MILLISECONDS, withNotificationsAlone } from '../support/exclusive';
import { dateIn, daysAfter, daysAgo, mailDateIn, numberIn } from '../support/formats';
import { MAIL_SENDER, type Mail } from '../support/mail';
import type { NamedRecord } from '../support/masterData';
import { Notifications } from '../support/notifications';
import { StockPage } from '../support/stockPage';
import { expect, test } from '../support/test';
import type { Language } from '../support/texts';
import { uniqueName } from '../support/unique';
import type { TestUser } from '../support/users';

const PERMISSIONS = ['STOCK_READ', 'STOCK_BOOK'] as const;

/** Of the test itself, as every test has it; waiting for others comes on top. */
const OWN_TIME_MILLISECONDS = 90_000;
test.describe.configure({ timeout: OWN_TIME_MILLISECONDS + NOTIFICATIONS_WAIT_MILLISECONDS });

interface Notified {
  type: string;
  product?: { id: number };
}

test('Q-QA-5 W02.3 W00.5 FM-CH-2 FM-CH-4 FM-N-1 FM-N-2 FM-N-4: stock to be chilled is reported at the bell, on the '
  + 'start page and by one mail in the language of each recipient, and moving it to the fridge settles it', async ({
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
  const chilling = { consumeLocationId: fridge.id, chillMode: 'DAYS_BEFORE_DUE', chillDays } as const;
  const kefir = await masterData.product(uniqueName('Kefir'), bottle, chilling);
  const juice = await masterData.product(uniqueName('Juice'), bottle, chilling);
  const chillFrom = daysAgo(2);
  const amount = 2.5;
  const entry = { amount, purchasedOn: daysAgo(5), dueDate: daysAfter(chillFrom, chillDays) };

  /** The notifications follow a booking in a thread of their own (FM-N-1). */
  const reported = async (product: NamedRecord): Promise<string[]> =>
    (await administrator.getAll<Notified>('/notifications'))
      .filter((notification) => notification.product?.id === product.id).map(({ type }) => type);

  /** Its day to be chilled from is over when it is booked. */
  async function letBecomeDue(product: NamedRecord): Promise<void> {
    await stock.purchase(product, { ...entry, unit: bottle, location: cellar });
    await expect.poll(() => reported(product)).toEqual(['TO_CHILL']);
  }

  const notifications = new Notifications(german);
  const pageOf = (product: NamedRecord): StockPage => new StockPage(german, 'de', product, bottle);
  const onStartPage = (product: NamedRecord): Locator => notifications.about(product, notifications.onStartPage);
  const atBell = (product: NamedRecord): Locator => notifications.about(product, notifications.atBell);
  const move = (product: NamedRecord, place: Locator): Locator => place.getByRole('button', { exact: true,
    name: t('web.notifications.ofProduct', [t('web.notifications.moveTo', [fridge.name]), product.name]) });

  async function expectToChill(product: NamedRecord, notification: Locator): Promise<void> {
    await expect(notification).toHaveCount(1);
    for (const shown of [t('common.enum.NotificationType.TO_CHILL'),
      t('web.notifications.entry', [pageOf(product).amount(amount), cellar.name]),
      t('web.notifications.toChill', [dateIn('de', chillFrom)])]) {
      await expect(notification.getByText(shown, { exact: true })).toBeVisible();
    }
    await expect(move(product, notification)).toBeVisible();
  }

  /** The mails that name the product. */
  const mailsAbout = async (user: TestUser, product: NamedRecord): Promise<Mail[]> => (await mails.mailsTo(user))
    .filter(({ lines }) => lines.some((line) => line.includes(product.name)));

  async function expectMail(user: TestUser, language: Language, product: NamedRecord): Promise<void> {
    await expect.poll(async () => (await mailsAbout(user, product)).length).toBe(1);
    const text = texts.in(language);
    const chilled = text('server.mail.notifications.stock',
      [product.name, numberIn(language, amount), bottle.abbreviation, cellar.name]);
    const [mail] = await mailsAbout(user, product);
    expect(mail).toMatchObject({ from: MAIL_SENDER, to: [user.email],
      subject: text('server.mail.notifications.subjectToChill') });
    expect(mail?.lines).toEqual(expect.arrayContaining([
      text('server.mail.notifications.heading', [text('common.enum.NotificationType.TO_CHILL')]),
      text('server.mail.notifications.toChillAt', [chilled, mailDateIn(language, chillFrom), fridge.name]),
      text('server.mail.notifications.reason')]));
  }

  async function expectMoved(product: NamedRecord): Promise<void> {
    await expect(page.getByRole('status').filter({ hasText: t('web.booking.done.transfer',
      [pageOf(product).subject(amount)]) })).toBeVisible();
    await expect.poll(() => reported(product)).toEqual([]);
  }

  await withNotificationsAlone(async () => {
    await letBecomeDue(kefir);

    await test.step('each recipient gets a mail in the own language (FM-N-2, FM-N-4)', async () => {
      await expectMail(reader, 'de', kefir);
      await expectMail(other, 'en', kefir);
    });

    await test.step('the next mail is about the next product only: nobody hears of the first one twice', async () => {
      await letBecomeDue(juice);
      for (const [user, language] of [[reader, 'de'], [other, 'en']] as const) {
        await expectMail(user, language, juice);
        expect(await mailsAbout(user, kefir)).toHaveLength(1);
      }
    });

    let unread = 0;

    await test.step('both are on the start page, and the bell counts them as unread (W02.3, W00.5)', async () => {
      await page.goto('/');
      await notifications.showAll();
      await expectToChill(kefir, onStartPage(kefir));
      await expectToChill(juice, onStartPage(juice));
      // This user has read nothing yet; what other tests left counts as well, so there can be more.
      await expect.poll(() => notifications.unread()).toBeGreaterThanOrEqual(2);
      unread = await notifications.unread();
    });

    await test.step('the bell shows them, and they count as read (W00.5, FM-N-2)', async () => {
      await notifications.openBell();
      await expectToChill(kefir, atBell(kefir));
      await expectToChill(juice, atBell(juice));
      // Nothing but the reading makes it fewer: only tests of this flow settle notifications, and this one is alone.
      await expect.poll(() => notifications.unread()).toBeLessThan(unread);
    });

    await test.step('the quick action at the bell moves one to the fridge: settled (FM-CH-4, FM-N-1)', async () => {
      await move(kefir, atBell(kefir)).click();
      await expectMoved(kefir);
      await expect(notifications.atBell).toBeVisible(); // the panel stays open: nothing took the focus
      await expect(atBell(kefir)).toHaveCount(0);
      await expect(atBell(juice)).toHaveCount(1);
      await expect(onStartPage(kefir)).toHaveCount(0);
    });

    await test.step('that of the start page does the same for the other one (W02.3)', async () => {
      await notifications.closeBell();
      await move(juice, onStartPage(juice)).click();
      await expectMoved(juice);
      await expect(onStartPage(juice)).toHaveCount(0);
    });
  });

  await test.step('both are in the fridge, and no further mail was sent', async () => {
    for (const product of [kefir, juice]) {
      const stockPage = pageOf(product);
      await stockPage.open();
      await stockPage.expectEntries([{ ...entry, location: fridge, isChilled: true }]);
    }
    for (const user of [reader, other]) {
      expect(await mailsAbout(user, kefir)).toHaveLength(1);
    }
  });
});
