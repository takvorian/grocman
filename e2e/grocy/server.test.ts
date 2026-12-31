/** The stand-in for Grocy against the recordings, on this machine and without the stack (`npm run check`). */
import assert from 'node:assert/strict';
import { once } from 'node:events';
import { request } from 'node:http';
import type { AddressInfo } from 'node:net';
import { after, before, test } from 'node:test';
import { GRAM, ownRecords, pathOf } from './household.ts';
import { readIndex, readTables, recordedFile, RECORDINGS, type GrocyRow } from './recordings.ts';
import { GROCY_KEY, grocyServer } from './server.ts';

const MARK = '0123456789';
const WRONG_KEY_STATUS = 401;
/** What the import sends (`GrocyClient`): the rows behind the last one read. */
const page = (table: string, last: number, limit: number): string =>
  `/api/objects/${table}?query%5B%5D=id%3E${last}&order=id%3Aasc&limit=${limit}`;

const log: string[] = [];
const server = grocyServer(RECORDINGS, (line) => log.push(line));
let address = '';

before(async () => {
  server.listen(0, '127.0.0.1');
  await once(server, 'listening');
  address = `http://127.0.0.1:${(server.address() as AddressInfo).port}`;
});
after(() => server.close());

function ask(path: string, key = GROCY_KEY, method = 'GET'): Promise<Response> {
  return fetch(address + path, { method, headers: { 'GROCY-API-KEY': key } });
}

async function rowsOf(path: string): Promise<GrocyRow[]> {
  const answer = await ask(path);
  assert.equal(answer.status, 200, path);
  return await answer.json() as GrocyRow[];
}

for (const { request, status, contentType, file } of readIndex(RECORDINGS)) {
  test(`answers as recorded: ${request} with ${status}`, async () => {
    const answer = await ask(request, status === WRONG_KEY_STATUS ? 'wrong' : GROCY_KEY);
    assert.equal(answer.status, status);
    assert.equal(answer.headers.get('content-type'), contentType);
    const [body, recorded] = [Buffer.from(await answer.arrayBuffer()), recordedFile(RECORDINGS, file)];
    if (contentType === 'application/json') {
      assert.deepEqual(JSON.parse(body.toString()), JSON.parse(recorded.toString()));
    } else {
      assert.ok(body.equals(recorded));
    }
  });
}

test('gives every table page by page, as the import reads it, and an empty page behind the last row', async () => {
  // The rows of a view of Grocy (the resolved conversions) have no number of their own and are not read this way.
  const tables = [...readTables(RECORDINGS)].filter(([, rows]) => rows.every(({ id }) => id > 0));
  assert.ok(tables.length > 1);
  for (const [table, rows] of tables) {
    const read: GrocyRow[] = [];
    for (let last = 0, size = -1; size !== 0;) {
      const next = await rowsOf(page(table, last, 7));
      assert.ok(next.length <= 7);
      read.push(...next);
      size = next.length;
      last = next.at(-1)?.id ?? last;
    }
    assert.deepEqual(read, rows.toSorted((one, other) => one.id - other.id), table);
  }
});

test('orders the other way round too', async () => {
  const [last, ...others] = await rowsOf('/api/objects/products?order=id:desc');
  assert.ok(last !== undefined && others.every(({ id }) => id < last.id));
});

test('refuses a missing key everywhere, before it says whether there is such a thing', async () => {
  for (const path of ['/api/objects/products', '/api/objects/no_such_entity', '/api/nowhere']) {
    const answer = await fetch(address + path);
    assert.equal(answer.status, WRONG_KEY_STATUS);
    assert.equal(await answer.text(), '');
  }
});

test('answers an unknown path of the API with nothing at all, as Grocy does', async () => {
  const answer = await ask('/api/nowhere');
  assert.deepEqual([answer.status, await answer.text()], [200, '']);
});

test('does not guess: other filters, other orders and writing requests are 501', async () => {
  const products = '/api/objects/products';
  for (const query of ['query[]=name=x', 'order=name', 'limit=abc', 'offset=-1', 'search=x']) {
    assert.equal((await ask(`${products}?${query}`)).status, 501, query);
  }
  assert.equal((await ask(products, GROCY_KEY, 'POST')).status, 501);
});

test('answers a malformed address with 400 and goes on answering', async () => {
  // As they are: `fetch` would refuse or repair them.
  const statusOf = (path: string) => new Promise((resolve, reject) => {
    request(address, { path, headers: { 'GROCY-API-KEY': GROCY_KEY } }, (response) => {
      response.resume().on('end', () => { resolve(response.statusCode); });
    }).on('error', reject).end();
  });
  for (const path of ['/api/objects/%', '/api/objects/%E0%A4%A', '/api/files/productpictures/%zz', '//']) {
    assert.equal(await statusOf(path), 400, path);
    assert.equal((await ask('/api/system/info')).status, 200);
  }
});

test('knows no other addresses', async () => {
  for (const path of ['/', '/elsewhere/api/system/info', '/households/short/api/system/info']) {
    assert.equal((await ask(path)).status, 404, path);
  }
});

test('a household of a test has records of its own beside the recorded ones, and changes them later', async () => {
  const own = ownRecords(MARK);
  const recorded = await rowsOf('/api/objects/products');
  const namesOf = async (state: 'first' | 'later'): Promise<unknown[]> => {
    const rows = await rowsOf(`${pathOf(MARK, state)}/api/objects/products?order=id`);
    assert.deepEqual(rows.slice(0, recorded.length), recorded);
    return rows.slice(recorded.length).map(({ id, name }) => [id, name]);
  };
  const { renamed, steady, known, gone, added } = own;
  const listed = (...products: { id: number; name: string }[]) => products.map(({ id, name }) => [id, name]);
  assert.deepEqual(await namesOf('first'), listed(renamed, steady, known, gone));
  assert.deepEqual(await namesOf('later'), listed({ ...renamed, name: renamed.laterName }, steady, known, added));
  const units = await rowsOf(`${pathOf(MARK, 'first')}/api/objects/quantity_units`);
  assert.deepEqual(units.slice(-2).map(({ name }) => name), [own.unit.name, GRAM.name]);
  assert.deepEqual((await rowsOf(`${pathOf(MARK, 'later')}/api/objects/quantity_units`)).slice(-2), units.slice(-2));
  for (const table of ['locations', 'shopping_locations', 'product_groups']) {
    const added = (await rowsOf(`${pathOf(MARK, 'first')}/api/objects/${table}`)).at(-1);
    assert.match(String(added?.['name']), new RegExp(`${MARK}$`));
    assert.deepEqual((await rowsOf(`${pathOf(MARK, 'later')}/api/objects/${table}`)).at(-1), added);
  }
});

test('the pictures of a household are the recorded one and gone later, an unknown one never was there', async () => {
  const [found, unknown] = ['/api/files/productpictures/azN2cTBob25pZy5wbmc=',
    '/api/files/productpictures/Z2lidC1lcy1uaWNodC5wbmc='];
  const [picture, error] = ['file-product-picture.png', 'error-unknown-picture.json']
    .map((file) => recordedFile(RECORDINGS, file));
  const answered = async (path: string): Promise<unknown> => {
    const answer = await ask(path);
    return [answer.status, Buffer.from(await answer.arrayBuffer())];
  };
  assert.deepEqual(await answered(pathOf(MARK, 'first') + found), [200, picture]);
  for (const path of [pathOf(MARK, 'first') + unknown, pathOf(MARK, 'later') + found, pathOf(MARK, 'empty') + found]) {
    assert.deepEqual(await answered(path), [404, error], path);
  }
});

test('the stock of a household changes later and is used up at last; its barcodes stay', async () => {
  const { stock, barcodes } = ownRecords(MARK);
  const recorded = { stock: await rowsOf('/api/objects/stock'), codes: await rowsOf('/api/objects/product_barcodes') };
  const amounts = async (state: 'first' | 'later'): Promise<unknown> => {
    const rows = await rowsOf(`${pathOf(MARK, state)}/api/objects/stock`);
    assert.deepEqual(rows.slice(0, recorded.stock.length), recorded.stock);
    return Object.fromEntries(rows.slice(recorded.stock.length).map(({ id, amount }) => [id, amount]));
  };
  const { followed, drawn, kept, usedUp, unreadable, missing, added } = stock;
  assert.deepEqual(await amounts('first'), Object.fromEntries(
    [followed, drawn, kept, usedUp, unreadable, missing].map(({ id, amount }) => [id, amount])));
  assert.deepEqual(await amounts('later'), { [followed.id]: followed.later.amount, [drawn.id]: drawn.later.amount,
    [kept.id]: kept.amount, [unreadable.id]: unreadable.later.amount, [added.id]: added.amount });
  assert.deepEqual(await rowsOf(`${pathOf(MARK, 'empty')}/api/objects/stock`), []);
  for (const state of ['first', 'later', 'empty'] as const) {
    const rows = await rowsOf(`${pathOf(MARK, state)}/api/objects/product_barcodes`);
    assert.deepEqual(rows.slice(recorded.codes.length).map(({ barcode }) => barcode),
      Object.values(barcodes).map(({ code }) => code));
  }
});

test('another mark gives other numbers and names', () => {
  const [one, other] = [ownRecords(MARK), ownRecords('1123456789')];
  assert.notEqual(one.renamed.id, other.renamed.id);
  assert.notEqual(one.renamed.name, other.renamed.name);
});

test('its log names requests and their status, never the key', async () => {
  await ask('/api/system/info');
  assert.equal(log.at(-1), 'GET /api/system/info 200');
  assert.ok(log.every((line) => !line.includes(GROCY_KEY)));
});
