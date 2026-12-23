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
});
