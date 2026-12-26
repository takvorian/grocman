import { beforeEach, describe, expect, it } from 'vitest';
import { FakeServer } from '@/test/fakeServer';
import { household, installProductsServer, PRODUCTS_PATH, type ProductsState } from './productsServer';

/** The test server refuses what the backend refuses, in the same order: else a page test proves too little. */
describe('the test server of products (FM-P, FM-NU, FM-K-4)', () => {
  const flour = { name: 'Flour', kind: 'FOOD', keyIds: [] as number[], active: true, stockTracked: true,
    checkStockInRecipes: true, freezable: true, openedCountsAsMissing: false, moveOnOpen: false, dueType: 'BEST_BEFORE',
    neverExpires: false, chillMode: 'NONE', stockUnitId: 1, version: 0 };
  let server: FakeServer;
  let state: ProductsState;

  async function answer(method: string, path: string, body?: unknown, version?: number): Promise<Response> {
    const request = new Request(`http://localhost:3000${path}`, { method,
      headers: version === undefined ? {} : { 'If-Match': `"${version}"` },
      ...(body === undefined ? {} : { body: JSON.stringify(body) }) });
    return server.handlerFor(method, path.split('?')[0]!)(request);
  }
  async function refusal(...call: Parameters<typeof answer>): Promise<[number, ...string[]]> {
    const response = await answer(...call);
    const { code, errors = [] } = (response.status === 204 ? {} : await response.json()) as {
      code?: string; errors?: { field: string; code: string }[];
    };
    return [response.status, ...(errors.length > 0 ? errors.map((error) => `${error.field} ${error.code}`) : [code ?? ''])];
  }
  const put = (id: number, changes: object) => refusal('PUT', `${PRODUCTS_PATH}/${id}`, { ...flour, ...changes });
  async function names(query: string): Promise<string[]> {
    const { content } = await (await answer('GET', `${PRODUCTS_PATH}?${query}`)).json() as { content: { name: string }[] };
    return content.map(({ name }) => name);
  }

  beforeEach(() => {
    server = new FakeServer();
    state = installProductsServer(server, household());
  });

  it('FM-P-1: the version comes before the name, the name before everything else', async () => {
    expect(await put(2, { version: 9, name: '' })).toEqual([409, 'CONCURRENT_MODIFICATION']);
    expect(await put(2, { name: ' ', stockUnitId: 999 })).toEqual([400, 'name REQUIRED']);
    expect(await put(2, { name: 'MILK', stockUnitId: 999 })).toEqual([409, 'name NAME_NOT_UNIQUE']);
    expect(await put(999, {})).toEqual([404, 'NOT_FOUND']);
    expect(await put(2, { stockUnitId: undefined })).toEqual([400, 'stockUnitId NOT_NULL']);
    expect(await put(2, { minStockAmount: -1, defaultDueDays: 36_501, tareWeight: 1.23456 }))
      .toEqual([400, 'minStockAmount POSITIVE_OR_ZERO', 'tareWeight AMOUNT', 'defaultDueDays MAX']);
  });

  it('FM-P-2, FM-P-3, FM-CH-1, D35: every other violated rule is named at once', async () => {
    expect(await put(2, { parentProductId: 2, stockTracked: false, minStockAmount: 1, neverExpires: true,
      defaultDueDays: 3, chillMode: 'DAYS_BEFORE_DUE' })).toEqual([400, 'minStockAmount STOCK_NOT_TRACKED',
      'defaultDueDays NEVER_EXPIRES', 'chillMode NEVER_EXPIRES', 'chillDays NOT_NULL', 'parentProductId PARENT_IS_SELF']);
    expect(await put(2, { parentProductId: 4 })).toEqual([400, 'parentProductId PARENT_IS_CHILD']);
    expect(await put(3, { name: 'Cheese', parentProductId: 2 })).toEqual([400, 'parentProductId PRODUCT_HAS_CHILDREN']);
  });

  it('FM-P-1, FM-K-4: a record is known and active, unless the product has it already', async () => {
    expect(await put(2, { stockUnitId: 6, productGroupId: 4, defaultStoreId: 999, keyIds: [11, 999] }))
      .toEqual([400, 'stockUnitId REFERENCE_INACTIVE', 'productGroupId REFERENCE_INACTIVE', 'defaultStoreId UNKNOWN_ID',
        'keyIds[0] KEY_NOT_FOR_PRODUCTS', 'keyIds[1] UNKNOWN_ID']);
    state.products[1]!.productGroupId = 4;
    expect((await put(2, { productGroupId: 4 }))[0]).toBe(200);
  });

  it('FM-NU-1, FM-NU-2, FM-NU-4: reference amount, kJ and warnings come from the server; lists have no warnings', async () => {
    const response = await answer('PUT', `${PRODUCTS_PATH}/2`, { ...flour,
      nutrition: { energyKcal: 155, fat: 60, saturatedFat: 61, carbohydrates: 50, sugar: 51 } });
    const { nutrition } = await response.json() as { nutrition: Record<string, unknown> };
    expect(nutrition).toMatchObject({ refAmount: 100, refUnit: { abbreviation: 'g' }, energyKj: 649, warnings: [
      { code: 'SATURATED_FAT_EXCEEDS_FAT' }, { code: 'SUGAR_EXCEEDS_CARBOHYDRATES' }, { code: 'SUM_EXCEEDS_REFERENCE' }] });
    const list = await (await answer('GET', `${PRODUCTS_PATH}?q=flour`)).json() as { content: { nutrition: object }[] };
    expect(list.content[0]?.nutrition).not.toHaveProperty('warnings');
  });

  it('FM-P-7: a bulk change is checked in three stages, names every error of one and saves all or nothing', async () => {
    const patch = (...changes: object[]) => refusal('PATCH', PRODUCTS_PATH, { products: changes });
    expect(await patch()).toEqual([400, 'products SIZE']);
    expect(await patch({ id: 1, version: 0, active: 'x' }, { id: 2, version: 0, active: 1, tareWeight: -1 }))
      .toEqual([400, 'products[0].active INVALID']);
    expect(await patch({ id: 1, version: 0, tareWeight: -1, name: null }, { id: 999, version: 0, nutrition: { fat: 1.23456 } }))
      .toEqual([400, 'products[0].name NOT_NULL', 'products[0].tareWeight POSITIVE_OR_ZERO', 'products[1].nutrition.fat AMOUNT']);
    expect(await patch({ id: 1, version: 3, neverExpires: true }, { id: 999, version: 0 }, { id: 2, version: 0, name: 'MILK',
      labelText: 'x'.repeat(101) })).toEqual([400, 'products[0].version CONCURRENT_MODIFICATION', 'products[1].id UNKNOWN_ID',
      'products[2].name NAME_NOT_UNIQUE', 'products[0].defaultDueDays NEVER_EXPIRES', 'products[0].dueDaysAfterOpen NEVER_EXPIRES',
      'products[0].chillMode NEVER_EXPIRES', 'products[2].labelText TEXT_TOO_LONG']);
    expect(await patch({ id: 1, version: 0, tareWeight: 1 }, { id: 2, version: 9 }))
      .toEqual([409, 'products[1].version CONCURRENT_MODIFICATION']);
    expect(await patch({ id: 2, version: 0, name: 'milk' })).toEqual([409, 'products[0].name NAME_NOT_UNIQUE']);
    expect(state.products.every(({ version }) => version === 0)).toBe(true);
  });

  it('FM-P-7: products that swap their names count their versions twice, as the database lets go of the names first', async () => {
    const response = await answer('PATCH', PRODUCTS_PATH, { products: [{ id: 1, version: 0, name: 'Flour' },
      { id: 2, version: 0, name: 'Milk' }, { id: 3, version: 0, name: 'Blue cheese' }] });
    const { products } = await response.json() as { products: { name: string; version: number }[] };
    expect(products.map(({ name, version }) => [name, version])).toEqual([['Flour', 2], ['Milk', 2], ['Blue cheese', 1]]);
  });

  it('FM-P-7, FM-P-2: a parent is judged as active or not by what the same change makes of it', async () => {
    const change = (active: boolean, parent: number) => answer('PATCH', PRODUCTS_PATH, { products: [
      { id: 2, version: 0, parentProductId: parent }, { id: parent, version: 0, active }] });
    expect(await (await change(false, 5)).json()).toMatchObject({ errors: [{ field: 'products[0].parentProductId', code: 'REFERENCE_INACTIVE' }] });
    expect((await change(true, 6)).status).toBe(200);
  });

  it('FM-P-7, FM-P-2, FM-NU-4: a bulk change is judged by its result; null clears, warnings come with the answer', async () => {
    const response = await answer('PATCH', PRODUCTS_PATH, { products: [
      { id: 1, version: 0, name: 'Flour', description: null, nutrition: { saturatedFat: 9, salt: null } },
      { id: 2, version: 0, name: 'Milk', parentProductId: 4 }, { id: 4, version: 0, parentProductId: null },
      { id: 5, version: 0 }] });
    expect(response.status).toBe(200);
    const { products } = await response.json() as { products: { id: number; version: number; nutrition?: { warnings: object[] } }[] };
    expect(products.map(({ id, version }) => [id, version])).toEqual([[1, 2], [2, 2], [4, 1], [5, 0]]);
    expect(products[0]?.nutrition?.warnings).toEqual([{ code: 'SATURATED_FAT_EXCEEDS_FAT', field: 'nutrition.saturatedFat' }]);
    expect(state.products[0]).toMatchObject({ name: 'Flour', nutrition: { fat: 3.5, saturatedFat: 9 } });
    expect([state.products[0]?.description, state.products[0]?.nutrition?.salt]).toEqual([undefined, undefined]);
    expect((await answer('PATCH', PRODUCTS_PATH, { products: [{ id: 1, version: 2, nutrition: null }] })).status).toBe(200);
    expect(state.products[0]?.nutrition).toBeUndefined();
  });

  it('W00.6: filters and sorting; products without a value come last in both directions', async () => {
    expect(await names('topLevel=false')).toEqual(['Gouda']);
    expect(await names('keyId=81&storeId=1&kind=FOOD')).toEqual(['Milk']);
    expect(await names('stockTracked=false')).toEqual(['Salt']);
    expect((await names('sort=defaultLocation,asc')).slice(0, 2)).toEqual(['Milk', 'Flour']);
    expect((await names('sort=defaultLocation,desc')).slice(0, 2)).toEqual(['Flour', 'Milk']);
    expect(await refusal('GET', `${PRODUCTS_PATH}?sort=tareWeight,asc`)).toEqual([400, 'sort NOT_SORTABLE']);
  });

  it('FM-P-8: a product in use, also by its children, is not deleted', async () => {
    expect(await refusal('DELETE', `${PRODUCTS_PATH}/3`, undefined, 0)).toEqual([409, 'PRODUCT_IN_USE']);
    expect(await refusal('DELETE', `${PRODUCTS_PATH}/1`, undefined, 1)).toEqual([409, 'CONCURRENT_MODIFICATION']);
    expect(await refusal('DELETE', `${PRODUCTS_PATH}/2`, undefined, 0)).toEqual([204, '']);
  });

  describe('barcodes, conversions and nutrition values (FM-P-4, FM-U, FM-NU-5)', () => {
    const BARCODES = `${PRODUCTS_PATH}/2/barcodes`;
    const post = (body: object) => refusal('POST', BARCODES, body);
    const ofBarcodes = () => state.locations.units.conversions.filter(({ scope }) => scope === 'BARCODE');

    it('FM-P-4, D40: what a barcode is refused for, in the order of the backend', async () => {
      expect(await post({ amount: 0 })).toEqual([400, 'barcode NOT_NULL', 'amount POSITIVE']);
      expect(await post({ barcode: 'x', lastPrice: -1 })).toEqual([400, 'lastPrice POSITIVE_OR_ZERO']);
      expect(await post({ barcode: ' ', amount: 1 })).toEqual([400, 'barcode REQUIRED', 'unitId CONTENT_INCOMPLETE']);
      expect(await post({ barcode: 'a/b', unitId: 1 })).toEqual([400, 'barcode BARCODE_INVALID', 'amount CONTENT_INCOMPLETE']);
      expect(await post({ barcode: 'GRCY:p:1', storeId: 99 })).toEqual([400, 'barcode BARCODE_IS_LABEL', 'storeId UNKNOWN_ID']);
      expect(await post({ barcode: 'x', amount: 1, unitId: 6 })).toEqual([400, 'unitId REFERENCE_INACTIVE']);
      expect(await post({ barcode: '04001234567893' })).toEqual([409, 'barcode BARCODE_NOT_UNIQUE']);
      expect(await refusal('POST', `${PRODUCTS_PATH}/99/barcodes`, { barcode: 'x' })).toEqual([404, 'NOT_FOUND']);
      expect(await refusal('PUT', `${PRODUCTS_PATH}/1/barcodes/11`, { barcode: '', version: 9 }))
        .toEqual([409, 'CONCURRENT_MODIFICATION']);
      expect(await refusal('GET', '/api/v1/barcodes/unknown')).toEqual([404, 'BARCODE_NOT_FOUND']);
    });

    it('FM-P-4, D40 (e): the conversion of a barcode follows its content, the units of the product and its end', async () => {
      expect((await answer('POST', BARCODES, { barcode: 'x', amount: 500, unitId: 1 })).status).toBe(201);
      expect(ofBarcodes()).toHaveLength(1);
      await answer('PUT', `${PRODUCTS_PATH}/2`, { ...flour, purchaseUnitId: 4 });
      expect(ofBarcodes().at(-1)).toMatchObject({ fromUnitId: 4, factor: 500, toUnitId: 1 });
      expect(await refusal('DELETE', `/api/v1/unit-conversions/${ofBarcodes().at(-1)?.id}`, undefined, 0))
        .toEqual([422, 'BARCODE_CONVERSION_READ_ONLY']);
      await answer('DELETE', `${PRODUCTS_PATH}/2`, undefined, state.products[1]!.version);
      expect(ofBarcodes()).toHaveLength(1);
      expect(state.barcodes.some(({ productId }) => productId === 2)).toBe(false);
    });

    it('FM-U-1, FM-U-3: a conversion exists once per owner; resolving refuses as the backend does', async () => {
      const body = { fromUnitId: 4, factor: 2, toUnitId: 2 };
      expect(await refusal('POST', '/api/v1/unit-conversions', { ...body, productId: 99 })).toEqual([400, 'productId UNKNOWN_ID']);
      expect(await refusal('POST', '/api/v1/unit-conversions', { ...body, productId: 3 })).toEqual([409, 'CONVERSION_EXISTS']);
      expect((await answer('POST', '/api/v1/unit-conversions', { ...body, productId: 4 })).status).toBe(201);
      const resolve = (query: string) => refusal('GET', `/api/v1/unit-conversions/resolve?${query}`);
      expect(await resolve('amount=1&from=99&to=98')).toEqual([400, 'from UNIT_UNKNOWN', 'to UNIT_UNKNOWN']);
      expect(await resolve('amount=1&from=4&to=1&productId=3&barcode=MILK-2')).toEqual([400, 'barcode BARCODE_NOT_OF_PRODUCT']);
      expect(await resolve('amount=1&from=4&to=1&barcode=none')).toEqual([400, 'barcode BARCODE_UNKNOWN']);
      expect(await resolve('amount=1&from=4&to=1')).toEqual([422, 'CONVERSION_NOT_FOUND']);
      expect(await resolve('amount=0.0001&from=1&to=2')).toEqual([422, 'CONVERSION_OUT_OF_RANGE']);
      const { result, steps } = await (await answer('GET',
        '/api/v1/unit-conversions/resolve?amount=1&from=4&to=1&productId=4')).json() as { result: number; steps: { level: string }[] };
      expect([result, ...steps.map(({ level }) => level)]).toEqual([2000, 'PRODUCT', 'GLOBAL']);
    });

    it('FM-NU-5: without a table there is a reason, no refusal', async () => {
      const response = await answer('GET', `${PRODUCTS_PATH}/2/nutrition?amount=1&unit=1`);
      expect(await response.json()).toMatchObject({ computable: false, reason: 'NO_NUTRITION_TABLE' });
      expect(await refusal('GET', `${PRODUCTS_PATH}/2/nutrition?amount=1&unit=99`)).toEqual([400, 'unit UNIT_UNKNOWN']);
    });
  });
});
