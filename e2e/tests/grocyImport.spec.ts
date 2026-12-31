import { IMPORT_WAITS_MILLISECONDS, withImportsAlone } from '../support/exclusive';
import { dateIn, dateTimeIn, numberIn } from '../support/formats';
import { GROCY_KEY } from '../support/grocy';
import { goneIn, Household, ownRecords, type Situation } from '../support/household';
import { expectReport, ImportPage } from '../support/importPage';
import { ProductPage } from '../support/productPage';
import { expect, test } from '../support/test';
import { uniqueMark } from '../support/unique';

/** What the test itself may take, besides waiting for the imports of others. */
const OWN_TIME_MILLISECONDS = 120_000;
const WRONG_KEY = 'notTheKeyOfTheStandIn';
/** Of the recorded system information (`system-info.json`). */
const [GROCY_VERSION, RELEASED_ON, TIME_ZONE] = ['4.8.0', '2026-12-18', 'Europe/Berlin'];
/** Numbers of products in the recorded Grocy. */
const [FLOUR, TOMATOES, CHILD] = [2, 1, 8];

test.describe.configure({ timeout: OWN_TIME_MILLISECONDS + IMPORT_WAITS_MILLISECONDS });

test('Q-QA-5 W26.1 W26.2 W26.3 W26.4 FM-IMP-1 FM-IMP-2 FM-IMP-3 FM-IMP-5 D84: the first import from Grocy brings the '
  + 'master data and the products, a second one finds nothing to do', async ({
  administrator, app, clock, grocy, page, t, users,
}) => {
  const user = await users.signedIn({ permissions: ['SETTINGS_ADMIN', 'MASTERDATA_READ'] });
  const mark = uniqueMark();
  // The recorded household with records no import has seen yet, so there is something to ask and to create in a kept
  // stack too.
  const household = Household.of(mark);
  const { unit, location } = ownRecords(mark);
  const abbreviation = `cr${mark}`;

  const last = await withImportsAlone(async () => {
    const importPage = await ImportPage.open(app, grocy);
    const earlier = await grocy.runs();
    // The recorded records are there already if another flow, or a run before this one, has imported them.
    const before: Situation = { behaviour: 'UPDATE', ...await grocy.before() };

    await test.step('with a wrong key the page says so, and nothing is imported (W26.1)', async () => {
      await importPage.connect(household.address, WRONG_KEY);
      await importPage.expectConnection('accessRefused', { httpStatus: '401' });
      await importPage.expectPreviewRefused('server.error.GROCY_NOT_READABLE');
      expect(await grocy.runs()).toEqual(earlier);
    });

    await test.step('with the right key it names the Grocy it reaches (W26.1, FM-IMP-2)', async () => {
      await importPage.connect(household.address, GROCY_KEY);
      await importPage.expectConnection('ok',
        { version: GROCY_VERSION, releaseDate: dateIn('en', RELEASED_ON), timeZone: TIME_ZONE });
    });

    const gone = await test.step('the preview counts, hints and asks; an answer is kept (W26.2, W26.3)', async () => {
      await importPage.choose('UPDATE');
      await importPage.readPreview(household, before);
      await expect(importPage.question(unit.name, 'UNIT_ABBREVIATION')).toHaveValue(unit.name);
      await expect(importPage.question(unit.name, 'UNIT_KIND').getByRole('option', { selected: true }))
        .toHaveText(t('common.enum.UnitKind.PACKAGE'));
      await importPage.question(unit.name, 'UNIT_ABBREVIATION').fill(abbreviation);
      await importPage.question(location.name, 'LOCATION_TYPE')
        .selectOption({ label: t('common.enum.LocationType.COOLING') });

      const { hints } = await importPage.readPreview(household, before);
      await expect(importPage.question(unit.name, 'UNIT_ABBREVIATION')).toHaveValue(abbreviation);
      await expect(importPage.question(location.name, 'LOCATION_TYPE').getByRole('option', { selected: true }))
        .toHaveText(t('common.enum.LocationType.COOLING'));
      return goneIn(hints);
    });

    await test.step('the import is followed to its report, and everything is there (W26.4, FM-IMP-3)', async () => {
      await importPage.start(household, { ...before, gone });
      await household.expectImported(administrator);
    });

    return await test.step('a second import has nothing to ask, to create or to change (W26.2, FM-IMP-3)', async () => {
      const again: Situation = { behaviour: 'UPDATE', ...await grocy.before(), gone };
      const preview = await importPage.readPreview(household, again);
      expect(preview.questions.filter(({ answeredBefore }) => !answeredBefore)).toEqual([]);
      const run = await importPage.start(household, again);
      expect(run.stages.flatMap(({ counts }) => counts).filter(({ created, updated }) => created + updated > 0))
        .toEqual([]);
      await household.expectImported(administrator);
      return { run, counts: household.counts(again) };
    });
  });

  await test.step('the log lists the run and opens its messages (W26.4, FM-IMP-5)', async () => {
    const { run, counts } = last;
    const startedAt = dateTimeIn('en', clock.at(new Date(run.startedAt)));
    await page.getByRole('link', { name: t('web.settings.tab.system'), exact: true }).click();
    await page.getByRole('link', { name: t('web.settings.system.importsLink'), exact: true }).click();
    await expect(app.heading(t('web.import.runs.title'))).toBeVisible();
    const rows = page.getByRole('row').filter({ hasText: user.displayName });
    await expect(rows).toHaveCount(2);
    const row = rows.filter({ has: page.getByRole('link', { name: startedAt, exact: true }) }).first();
    for (const text of [t(`common.enum.ImportRunStatus.${run.status}`), numberIn('en', run.warnings),
      numberIn('en', run.errors), run.sourceAddress]) {
      await expect(row.getByRole('cell', { name: text, exact: true }).first()).toBeVisible();
    }
    await row.getByRole('link', { name: startedAt, exact: true }).click();
    await expect(app.heading(t('web.import.run.title', [startedAt]))).toBeVisible();
    await expectReport(app, run, counts);
    const { content } = await administrator.get<{ content: { recordName?: string; text: string }[] }>(
      `/imports/runs/${run.id}/messages`, { level: 'WARNING' });
    expect(content).not.toEqual([]);
    expect(content).toHaveLength(run.warnings);
    const messages = app.region('web.import.messages.title');
    // A list shows 25 at once, and a kept stack has more: one for each kind of record that other households had.
    await app.field('web.import.messages.level', messages)
      .selectOption({ label: t('common.enum.ImportMessageLevel.WARNING') });
    for (const { text } of content) {
      await expect(messages.getByRole('cell', { name: text, exact: true }).first()).toBeVisible();
    }
  });

  await test.step('units, location, store and product group are on their pages (W07.2, W08.1, W10)', async () => {
    await page.goto('/');
    await app.navigationLink('web.nav.units').click();
    await app.field('web.units.search').fill(unit.name);
    await expect(app.row(unit.name).getByRole('cell', { name: abbreviation, exact: true })).toBeVisible();
    const [kilogram, gram] = [5, 4].map((id) => household.nameOf('quantity_units', id)) as [string, string];
    await app.field('web.units.search').fill(kilogram);
    await page.getByRole('link', { name: kilogram, exact: true }).click();
    const conversions = app.region('web.units.conversions.heading', [kilogram]);
    const factor = numberIn('en', household.factorOf(kilogram, gram));
    await expect(app.row(`1 ${kilogram}`, conversions).getByRole('cell',
      { name: t('web.units.conversions.equals', [`${factor} ${gram}`]), exact: true })).toBeVisible();

    await app.navigationLink('web.nav.locations').click();
    const locations = page.getByRole('group', { name: t('web.locations.location.title'), exact: true });
    const [freezer, pantry] = [3, 4].map((id) => household.nameOf('locations', id)) as [string, string];
    for (const [name, type] of [[location.name, 'COOLING'], [freezer, 'FREEZER'], [pantry, 'NORMAL']] as const) {
      await app.field('web.locations.search', locations).fill(name);
      await expect(app.row(name, locations)
        .getByRole('cell', { name: t(`common.enum.LocationType.${type}`), exact: true })).toBeVisible();
    }

    await app.navigationLink('web.nav.stores').click();
    const stores = page.getByRole('group', { name: t('web.stores.store.title'), exact: true });
    const store = household.nameOf('shopping_locations', 1);
    await app.field('web.stores.search', stores).fill(store);
    await expect(app.row(store, stores)).toHaveCount(1);
    await expect(page.getByRole('group', { name: t('web.stores.group.title'), exact: true })
      .getByRole('link', { name: household.nameOf('product_groups', 7), exact: true })).toHaveCount(1);
  });

  const productPage = new ProductPage(app, 'en');
  for (const product of [CHILD, TOMATOES, FLOUR].map((id) => household.product(id))) {
    await test.step(`the page of "${product.name}" names units, group, parent, places, minimum`, async () => {
      await productPage.open(product);
      // The proposed abbreviation of a unit is its name.
      await productPage.expectMasterData(product, product.stockUnit);
    });
  }

  await test.step('the last one has its own conversion too (W04.3, FM-U-1)', async () => {
    const { name, purchaseUnit = '', stockUnit } = household.product(FLOUR);
    await productPage.show('conversions');
    const factor = numberIn('en', household.factorOf(purchaseUnit, stockUnit, name));
    await expect(app.row(`1 ${purchaseUnit}`, app.region('web.products.conversions.own')).getByRole('cell',
      { name: t('web.units.conversions.equals', [`${factor} ${stockUnit}`]), exact: true })).toBeVisible();
  });
});
