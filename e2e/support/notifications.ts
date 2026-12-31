import { expect, type Locator } from '@playwright/test';
import type { App } from './app';
import type { NamedRecord } from './masterData';
import { withAnyNumber } from './patterns';

const THOUSANDS = /[.,]/g;

/**
 * The open notifications at the bell (W00.5) and on the start page (W02.3). Everybody who may read the stock sees those
 * of all products, so what a test expects is always about a product of its own.
 *
 * Both places show the newest first, by the time they were reported. The start page shows all of them (at most 100) on
 * request ({@link showAll}); the bell only 8. What a test has just let become due inside `withNotificationsAlone` is
 * among them: what earlier runs left is older, and no other test reports anything meanwhile. What remains is the
 * comparison of the whole stock, a minute after the start and then every hour: if it falls into these seconds, it can
 * put new products below their minimum stock before them. One run of all tests leaves two such products, so 8 at once
 * need several runs on the same stack within the hour; those an import brings have enough stock before it lets go of
 * the notifications (`GrocyImports.alone`).
 */
export class Notifications {
  readonly onStartPage: Locator;
  readonly atBell: Locator;
  private readonly bell: Locator;

  constructor(private readonly app: App) {
    const header = app.page.getByRole('banner');
    const named = { name: app.t('web.notifications.title') };
    this.bell = header.getByRole('button', named);
    this.atBell = header.getByRole('region', { ...named, exact: true });
    this.onStartPage = app.page.getByRole('main').getByRole('region', { ...named, exact: true });
  }

  /** How many unread ones the bell names; `NaN` while it names none and does not say that there is none. */
  async unread(): Promise<number> {
    const name = await this.bell.getAttribute('aria-label') ?? '';
    const [, count] = withAnyNumber(this.app.t, 'web.notifications.bellUnread').exec(name) ?? [];
    return count === undefined ? (name === this.app.t('web.notifications.bell') ? 0 : NaN)
      : Number(count.replace(THOUSANDS, ''));
  }

  /** On the start page, once they are there: the button exists only when there are more than it shows by itself. */
  async showAll(): Promise<void> {
    await expect(this.onStartPage.getByRole('listitem')).not.toHaveCount(0);
    const all = this.onStartPage.getByRole('button', {
      name: withAnyNumber(this.app.t, 'web.notifications.showAll') });
    if (await all.isVisible()) {
      await all.click();
    }
  }

  async openBell(): Promise<void> {
    await this.bell.click();
    await expect(this.atBell).toBeVisible();
  }

  /** The open panel lies over the page below it. */
  async closeBell(): Promise<void> {
    await this.app.page.keyboard.press('Escape');
    await expect(this.atBell).toBeHidden();
  }

  /** The notifications about a product, in one of the two places. */
  about({ name }: NamedRecord, place: Locator): Locator {
    return place.getByRole('listitem').filter({ hasText: name });
  }
}
