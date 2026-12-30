import { Api, type Page } from '../support/api';
import { PRODUCT_GROUPS_WAIT_MILLISECONDS, withProductGroupsAlone } from '../support/exclusive';
import { numberIn } from '../support/formats';
import type { Unit } from '../support/masterData';
import { expect, test } from '../support/test';
import { uniqueMark, uniqueName } from '../support/unique';

const WRITER = { permissions: ['MASTERDATA_READ', 'MASTERDATA_WRITE'] } as const;

/** Of each test itself, as every test has it; waiting for the product groups comes on top. */
const OWN_TIME_MILLISECONDS = 90_000;
test.describe.configure({ timeout: OWN_TIME_MILLISECONDS + PRODUCT_GROUPS_WAIT_MILLISECONDS });

test('Q-QA-5 W07.1 W07.2 FM-U-1: a new unit gets a global conversion', async ({ app, masterData, page, t, users }) => {
  await users.signedIn(WRITER);
  const bottle = await masterData.unit('Bottle', 'PACKAGE');
  const crate = { name: uniqueName('Crate'), plural: uniqueName('Crates'), abbreviation: `c${uniqueMark()}` };
  const factor = 12;

  await test.step('create the unit (W07.1)', async () => {
    await page.goto('/');
    await app.navigationLink('web.nav.units').click();
    await app.button('web.units.new').click();
    const dialog = app.dialog('web.units.create.title');
    await app.field('web.units.unit.name', dialog).fill(crate.name);
    await app.field('web.units.unit.namePlural', dialog).fill(crate.plural);
    await app.field('web.units.unit.abbreviation', dialog).fill(crate.abbreviation);
    await app.field('web.units.unit.kind', dialog).selectOption({ label: t('common.enum.UnitKind.PACKAGE') });
    await app.button('web.record.create', dialog).click();
    await expect(dialog).toBeHidden();
    const panel = app.region('web.units.unit.heading', [crate.name]);
    await expect(app.field('web.units.unit.namePlural', panel)).toHaveValue(crate.plural);
  });

  await test.step('add its global conversion (W07.2)', async () => {
    const conversions = app.region('web.units.conversions.heading', [crate.name]);
    await app.button('web.units.conversions.add', conversions).click();
    const dialog = app.dialog('web.units.conversion.newTitle');
    await expect(app.field('web.units.conversion.fromUnit', dialog).getByRole('option', { selected: true }))
      .toHaveText(t('web.units.conversion.unitOption', [crate.name, crate.abbreviation]));
    await app.field('web.units.conversion.factor', dialog).fill(String(factor));
    await app.field('web.units.conversion.toUnit', dialog)
      .selectOption({ label: t('web.units.conversion.unitOption', [bottle.name, bottle.abbreviation]) });
    await app.button('web.form.save', dialog).click();
    await expect(dialog).toBeHidden();
    const row = app.row(`1 ${crate.name}`, conversions);
    await expect(row.getByRole('cell', {
      name: t('web.units.conversions.equals', [`${factor} ${bottle.abbreviation}`]), exact: true })).toBeVisible();
    await expect(row.getByRole('cell', { name: t('common.enum.ConversionScope.GLOBAL'), exact: true })).toBeVisible();
  });

  const api = new Api(page.request);
  const [created] = (await api.getAll<Unit>('/units')).filter(({ name }) => name === crate.name);
  expect(created)
    .toMatchObject({ name: crate.name, namePlural: crate.plural, abbreviation: crate.abbreviation, kind: 'PACKAGE' });
  // Every product converts with it, in both directions (FM-U-2).
  const product = await masterData.product(uniqueName('Juice'), bottle);
  expect(await api.get('/unit-conversions/resolve', { productId: product.id, amount: 24, from: bottle.abbreviation,
    to: crate.abbreviation })).toMatchObject({ result: 2 });
});

test('Q-QA-5 W08.1 W08.4 FM-L-1: a product gets a new cooled location and a new container type', async ({
  app, masterData, page, users,
}) => {
  await users.signedIn({ ...WRITER, language: 'de' });
  const german = app.in('de');
  const { t } = german;
  const litre = await masterData.shippedUnit('LITRE');
  const fridge = uniqueName('Fridge');
  const jar = uniqueName('Clip jar');
  const tare = 412.5;

  await test.step('create the location (W08.1)', async () => {
    await page.goto('/');
    await german.navigationLink('web.nav.locations').click();
    await german.button('web.locations.location.new').click();
    const dialog = german.dialog('web.locations.location.new');
    await german.field('web.locations.location.name', dialog).fill(fridge);
    await german.field('web.locations.location.type', dialog)
      .selectOption({ label: t('common.enum.LocationType.COOLING') });
    await german.button('web.record.create', dialog).click();
    await expect(dialog).toBeHidden();
    const locations = page.getByRole('group', { name: t('web.locations.location.title'), exact: true });
    await german.field('web.locations.search', locations).fill(fridge);
    await expect(german.row(fridge, locations)
      .getByRole('cell', { name: t('common.enum.LocationType.COOLING'), exact: true })).toBeVisible();
  });

  await test.step('create the container type (W08.4)', async () => {
    await german.button('web.locations.containerType.new').click();
    const dialog = german.dialog('web.locations.containerType.new');
    await german.field('web.locations.containerType.name', dialog).fill(jar);
    await german.field('web.locations.containerType.tareWeight', dialog).fill(numberIn('de', tare));
    await german.field('web.locations.containerType.capacity', dialog).fill('1');
    await german.field('web.locations.containerType.capacityUnit', dialog)
      .selectOption({ label: t('web.locations.containerType.unitOption', [litre.name, litre.abbreviation]) });
    await german.button('web.record.create', dialog).click();
    await expect(dialog).toBeHidden();
    const containerTypes = page.getByRole('group', { name: t('web.locations.containerType.title'), exact: true });
    await german.field('web.locations.search', containerTypes).fill(jar);
    const row = german.row(jar, containerTypes);
    await expect(row.getByRole('cell', { name: numberIn('de', tare), exact: true })).toBeVisible();
    await expect(row.getByRole('cell', { name: `1 ${litre.abbreviation}`, exact: true })).toBeVisible();
  });

  await test.step('a new product is saved with both (W04.2)', async () => {
    const jam = uniqueName('Jam');
    await page.goto('/products/new');
    await german.field('web.products.name').fill(jam);
    await german.field('web.products.amounts.stockUnit').selectOption({ label: litre.name });
    await german.button('web.lookup.allFields').click();
    await german.field('web.products.storage.defaultLocation').selectOption({ label: fridge });
    await german.field('web.products.amounts.containerType').selectOption({ label: jar });
    await german.button('web.form.save').click();
    await expect(german.heading(jam)).toBeVisible();
    await page.reload();
    await expect(german.field('web.products.storage.defaultLocation').getByRole('option', { selected: true }))
      .toHaveText(fridge);
    await expect(german.field('web.products.amounts.containerType').getByRole('option', { selected: true }))
      .toHaveText(jar);
    const { content } = await new Api(page.request).get<Page<unknown>>('/products', { q: jam });
    expect(content)
      .toMatchObject([{ name: jam, defaultLocation: { name: fridge }, defaultContainerType: { name: jar } }]);
  });
});

test('Q-QA-5 W10.1 W10.2 W10.3 FM-L-3: a store keeps an order of its own for the product groups', async ({
  app, page, t, users,
}) => {
  await users.signedIn(WRITER);
  const store = uniqueName('Corner shop');
  const [fruit, dairy] = [uniqueName('Fruit'), uniqueName('Dairy')];
  const groups = page.getByRole('group', { name: t('web.stores.group.title'), exact: true });
  const order = groups.getByRole('list', { name: t('web.stores.order.storeTitle', [store]), exact: true });
  const ofThisTest = (list: typeof order) => list.getByRole('link')
    .filter({ hasText: new RegExp(`^(${fruit}|${dairy})$`) });
  const chooseStore = () => app.field('web.stores.order.source').selectOption({ label: store });

  await test.step('create the store (W10.1)', async () => {
    await page.goto('/');
    await app.navigationLink('web.nav.stores').click();
    await app.button('web.stores.store.new').click();
    const dialog = app.dialog('web.stores.store.new');
    await app.field('web.stores.store.name', dialog).fill(store);
    await app.button('web.record.create', dialog).click();
    await expect(dialog).toBeHidden();
  });

  await withProductGroupsAlone(async () => {
    await test.step('create the product groups; the store follows the default order (W10.2)', async () => {
      for (const group of [fruit, dairy]) {
        await app.button('web.stores.group.new').click();
        const dialog = app.dialog('web.stores.group.new');
        await app.field('web.stores.group.name', dialog).fill(group);
        await app.button('web.record.create', dialog).click();
        await expect(dialog).toBeHidden();
      }
      await chooseStore();
      await expect(page.getByText(t('web.stores.order.followsDefault'), { exact: true })).toBeVisible();
      await expect(ofThisTest(order)).toHaveText([fruit, dairy]);
    });

    await test.step('move a group up: the store has an order of its own (W10.3)', async () => {
      await order.getByRole('button', { name: t('web.order.moveUp', [dairy]), exact: true }).click();
      await expect(page.getByText(t('web.stores.order.own'), { exact: true })).toBeVisible();
      await expect(ofThisTest(order)).toHaveText([dairy, fruit]);
    });
  });

  await test.step('the order survives a reload, and the default order is as it was (FM-L-3)', async () => {
    await page.reload();
    const defaultOrder = groups.getByRole('list', { name: t('web.stores.order.defaultTitle'), exact: true });
    await expect(ofThisTest(defaultOrder)).toHaveText([fruit, dairy]);
    await chooseStore();
    await expect(page.getByText(t('web.stores.order.own'), { exact: true })).toBeVisible();
    await expect(ofThisTest(order)).toHaveText([dairy, fruit]);
  });
});

test('Q-QA-5 W09.1 W09.2 W09.3 FM-ST-1: a state change is set up for a product and copied to another', async ({
  app, masterData, page, t, users,
}) => {
  await users.signedIn(WRITER);
  const piece = await masterData.unit('Piece', 'COUNT');
  const mark = uniqueMark();
  const [egg, potato] = await Promise.all([
    masterData.product(`Egg ${mark}`, piece), masterData.product(`Potato ${mark}`, piece)]);
  const fridge = await masterData.location('Fridge');
  const cooked = uniqueName('cooked');
  const cook = uniqueName('Cook');
  const [days, factor] = [3, 0.95];
  const change = t('web.states.transition.change', [cook, t('web.states.transition.fresh'), cooked]);
  const nameFor = (product: string) => t('web.states.transition.name', [product, change]);

  await test.step('create the state and the action that proposes it (W09.1)', async () => {
    await page.goto('/');
    await app.navigationLink('web.nav.actionsStates').click();
    await app.button('web.states.state.new').click();
    const stateDialog = app.dialog('web.states.state.new');
    await app.field('web.states.name', stateDialog).fill(cooked);
    await app.field('web.states.state.color', stateDialog).fill('#C0392B');
    await app.button('web.record.create', stateDialog).click();
    await expect(stateDialog).toBeHidden();

    await app.button('web.states.action.new').click();
    const actionDialog = app.dialog('web.states.action.new');
    await app.field('web.states.name', actionDialog).fill(cook);
    // By the keyboard: the picture lies above the radio button.
    const symbol = actionDialog.getByRole('radio', { name: t('common.enum.ActionIcon.COOK'), exact: true });
    await symbol.press('Space');
    await expect(symbol).toBeChecked();
    await app.field('web.states.action.defaultState', actionDialog).selectOption({ label: cooked });
    await app.button('web.record.create', actionDialog).click();
    await expect(actionDialog).toBeHidden();
  });

  await test.step('create the state change (W09.2)', async () => {
    await app.button('web.states.transition.new').click();
    const dialog = app.dialog('web.states.transition.new');
    await app.field('web.states.transition.product', dialog).selectOption({ label: egg.name });
    await app.field('web.states.transition.action', dialog).selectOption({ label: cook });
    // The state the action proposes.
    await expect(app.field('web.states.transition.toState', dialog).getByRole('option', { selected: true }))
      .toHaveText(cooked);
    await app.field('web.states.transition.dueMode', dialog)
      .selectOption({ label: t('common.enum.TransitionDueMode.REPLACE') });
    await app.field('web.states.transition.dueDays', dialog).fill(String(days));
    await app.field('web.states.transition.targetLocation', dialog).selectOption({ label: fridge.name });
    await app.field('web.states.transition.yieldFactor', dialog).fill(String(factor));
    await app.button('web.record.create', dialog).click();
    await expect(dialog).toBeHidden();
  });

  await test.step('copy it to the other product (W09.3)', async () => {
    const panel = page.getByRole('region', { name: nameFor(egg.name), exact: true });
    await app.button('web.states.transition.copy.action', panel).click();
    const dialog = app.dialog('web.states.transition.copy.title');
    await expect(dialog.getByText(t('web.states.transition.copy.explanation', [nameFor(egg.name)]), { exact: true }))
      .toBeVisible();
    await app.field('web.states.transition.copy.search', dialog).fill(mark);
    await dialog.getByRole('checkbox', { name: potato.name, exact: true }).check();
    await app.button('web.states.transition.copy.save', dialog).click();
    await expect(dialog).toBeHidden();
    await expect(page.getByText(t('web.states.transition.copy.done', [1, potato.name]), { exact: true })).toBeVisible();
  });

  await test.step('the other product shows it (W04.5)', async () => {
    await page.goto(`/products/${potato.id}?tab=transitions`);
    const row = app.region('web.products.tab.transitions').getByRole('row').filter({ hasText: cook });
    for (const text of [cooked, t('web.states.transition.due.replace', [days]), fridge.name, numberIn('en', factor)]) {
      await expect(row.getByRole('cell', { name: text, exact: true })).toBeVisible();
    }
  });

  const { content } = await new Api(page.request).get<Page<unknown>>('/product-transitions', { productId: potato.id });
  expect(content).toMatchObject([{ product: { id: potato.id }, action: { name: cook }, toState: { name: cooked },
    dueMode: 'REPLACE', dueDays: days, targetLocation: { id: fridge.id }, yieldFactor: factor }]);
});
