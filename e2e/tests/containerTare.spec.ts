import type { Locator } from '@playwright/test';
import { Api } from '../support/api';
import type { App } from '../support/app';
import { numberIn } from '../support/formats';
import type { ContainerType, MasterData, NamedRecord } from '../support/masterData';
import type { Purchase, Stock, StoredEntry } from '../support/stock';
import { expect, test } from '../support/test';
import { uniqueName } from '../support/unique';

const [BEFORE, AFTER, OWN] = [120, 135.5, 90];

interface TareUse {
  following: number;
  ownTare: number;
}

/** A container type, and a product with an entry that has its tare, one with a tare of its own, and one without. */
async function entriesIn(masterData: MasterData, stock: Stock):
  Promise<{ type: ContainerType; product: NamedRecord; tares: () => Promise<StoredEntry['tareWeight'][]> }> {
  const [portion, shelf, type] = await Promise.all([masterData.unit('Portion', 'COUNT'), masterData.location('Shelf'),
    masterData.containerType('Tin', BEFORE)]);
  const product = await masterData.product(uniqueName('Soup'), portion);
  const purchase: Purchase = { amount: 2, unit: portion, location: shelf, containerType: type };
  const bought = [await stock.purchase(product, purchase),
    await stock.purchase(product, { ...purchase, tareWeight: OWN }),
    await stock.purchase(product, { ...purchase, leaveEmpty: ['TARE_WEIGHT'] })];
  const tares = async (): Promise<StoredEntry['tareWeight'][]> =>
    (await Promise.all(bought.map(({ entry }) => stock.stored(entry)))).map(({ tareWeight }) => tareWeight);
  expect(await tares()).toEqual([BEFORE, OWN, undefined]);
  return { type, product, tares };
}

/** The container type beside its list (W08.4), found as a user does. */
async function openType(app: App, { name }: NamedRecord): Promise<Locator> {
  await app.page.goto('/');
  await app.navigationLink('web.nav.locations').click();
  await app.region('web.locations.containerType.title').getByRole('link', { name, exact: true }).click();
  const panel = app.region('web.locations.containerType.heading', [name]);
  await expect(app.field('web.locations.containerType.tareWeight', panel)).toHaveValue(numberIn('de', BEFORE));
  return panel;
}

test('Q-QA-5 W08.4 FM-CT-1 FM-CT-2 D76: a changed tare goes into the entries that have it when the user says so, never '
  + 'into those with a tare of their own or none, and is no booking', async ({
  administrator, app, masterData, stock, users,
}) => {
  await users.signedIn({ permissions: ['MASTERDATA_READ', 'MASTERDATA_WRITE', 'STOCK_READ', 'STOCK_BOOK'],
    language: 'de' });
  const german = app.in('de');
  const { t } = german;
  const { type, product, tares } = await entriesIn(masterData, stock);
  const panel = await openType(german, type);

  await test.step('saving asks first, and says how many entries follow and how many keep theirs', async () => {
    await german.field('web.locations.containerType.tareWeight', panel).fill(numberIn('de', AFTER));
    await german.button('web.form.save', panel).click();
    const question = app.page.getByRole('alertdialog', { name: t('web.locations.tare.title'), exact: true });
    const { following, ownTare } = await administrator.get<TareUse>(`/container-types/${type.id}/tare-use`);
    expect([following, ownTare]).toEqual([1, 2]);
    for (const line of [t('web.locations.tare.change', [numberIn('de', BEFORE), numberIn('de', AFTER)]),
      t('web.locations.tare.following', [following]), t('web.locations.tare.own', [ownTare])]) {
      await expect(question.getByText(line, { exact: true })).toBeVisible();
    }
    expect(await administrator.get(`/container-types/${type.id}`)).toMatchObject({ tareWeight: BEFORE });
    await german.button('web.locations.tare.follow', question).click();
    await expect(question).toBeHidden();
  });

  await test.step('only the entry that had the tare of the type has the new one; nothing was booked', async () => {
    await expect.poll(tares).toEqual([AFTER, OWN, undefined]);
    expect(await administrator.get(`/container-types/${type.id}`)).toMatchObject({ tareWeight: AFTER });
    const rows = await administrator.getAll<{ type: string }>('/stock-transactions', { productId: product.id });
    expect(rows.map((row) => row.type)).toEqual(['PURCHASE', 'PURCHASE', 'PURCHASE']);
  });
});

test('Q-QA-5 W08.4 D76: a user who may not book is told that the entries keep their tare, and is not asked', async ({
  administrator, app, masterData, page, stock, users,
}) => {
  await users.signedIn({ permissions: ['MASTERDATA_READ', 'MASTERDATA_WRITE', 'STOCK_READ'], language: 'de' });
  const german = app.in('de');
  const { type, tares } = await entriesIn(masterData, stock);
  const panel = await openType(german, type);
  const tare = german.field('web.locations.containerType.tareWeight', panel);
  await expect(tare).toHaveAccessibleDescription(german.t('web.locations.containerType.tareHint'));
  await tare.fill(numberIn('de', AFTER));
  await german.button('web.form.save', panel).click();
  await expect.poll(() => administrator.get(`/container-types/${type.id}`)).toMatchObject({ tareWeight: AFTER });
  await expect(page.getByRole('alertdialog')).toHaveCount(0);
  expect(await tares()).toEqual([BEFORE, OWN, undefined]);

  await test.step('nor does the server let the entries follow for this user (403)', async () => {
    const { version, name } = await administrator.get<ContainerType>(`/container-types/${type.id}`);
    const refused = await new Api(page.request).send('PUT', `/container-types/${type.id}`,
      { name, version, active: true, tareWeight: BEFORE, stockEntriesFollow: true });
    expect(refused.status()).toBe(403);
    expect(await administrator.get(`/container-types/${type.id}`)).toMatchObject({ tareWeight: AFTER });
  });
});
