import { expect, type Locator } from '@playwright/test';
import type { App } from './app';
import type { NamedRecord } from './masterData';

/**
 * The open notifications at the bell (W00.5) and on the start page (W02.3). Everybody who may read the stock sees those
 * of all products, so what a test expects is always about a product of its own; both places show the newest first.
 */
export class Notifications {
  readonly onStartPage: Locator;
  readonly atBell: Locator;
  private readonly bell: Locator;

  constructor(app: App) {
    const header = app.page.getByRole('banner');
    const named = { name: app.t('web.notifications.title') };
    this.bell = header.getByRole('button', named);
    this.atBell = header.getByRole('region', { ...named, exact: true });
    this.onStartPage = app.page.getByRole('main').getByRole('region', { ...named, exact: true });
  }

  async openBell(): Promise<void> {
    await this.bell.click();
    await expect(this.atBell).toBeVisible();
  }

  /** The notifications about a product, in one of the two places. */
  about({ name }: NamedRecord, place: Locator): Locator {
    return place.getByRole('listitem').filter({ hasText: name });
  }
}
