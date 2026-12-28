import { describe, expect, it, vi } from 'vitest';
import { setUpApp, withSetup } from '@/test/app';
import { jsonResponse, problemResponse, type FakeServer } from '@/test/fakeServer';
import type { ChosenProduct } from './bookedProduct';
import { resolveCode, useProductSearch } from './productSearch';

const GRAM = { id: 1, name: 'Gram', namePlural: 'Grams', abbreviation: 'g', decimals: 0, kind: 'WEIGHT' as const };
const product = (id: number, name: string, stockTracked = true) => ({ id, name, active: true, stockTracked, stockUnit: GRAM });
const SCAN = '/api/v1/scan';
const PRODUCTS = '/api/v1/products';

function searching(before: (server: FakeServer) => void) {
  const { server } = setUpApp({ before });
  const choose = vi.fn();
  return { server, choose, search: withSetup(() => useProductSearch(choose)) };
}
const unknown = () => problemResponse(404, 'BARCODE_NOT_FOUND', 'Unknown barcode.');
const listed = (...content: object[]) => () => jsonResponse({ content, page: 0, size: 20, totalElements: content.length });

describe('finding the product of a booking (W00.4, FM-QR-2)', () => {
  it('W00.4: a barcode chooses its product with the package it stands for; no name is searched', async () => {
    const packageContent = { barcodeId: 4, amount: 500, unit: GRAM };
    const { server, choose, search } = searching((fake) => fake.on('GET', SCAN, () => jsonResponse({ product: product(2, 'Flour'), packageContent })));
    await search.scan('4001234567893');
    expect(choose).toHaveBeenCalledExactlyOnceWith({ id: 2, name: 'Flour', stockUnit: GRAM, scanned: { ...packageContent, code: '4001234567893' } });
    expect(server.requestsTo('GET', PRODUCTS)).toHaveLength(0);
  });

  it('W19.1: what is no code is a name: one product is chosen, several are offered, only those with stock are asked for', async () => {
    const { server, choose, search } = searching((fake) => fake.on('GET', SCAN, unknown).on('GET', PRODUCTS, listed(product(2, 'Flour'))));
    await search.search('flour');
    expect(choose).toHaveBeenCalledExactlyOnceWith({ id: 2, name: 'Flour', stockUnit: GRAM });
    expect(new URL(server.requestsTo('GET', PRODUCTS)[0]?.url ?? '').searchParams.get('stockTracked')).toBe('true');
    server.on('GET', PRODUCTS, listed(product(2, 'Flour'), product(3, 'Rye flour')));
    await search.search('flour');
    expect(search.found.value?.products.map(({ name }) => name)).toEqual(['Flour', 'Rye flour']);
    expect(choose).toHaveBeenCalledTimes(1);
  });

  it('W00.4: unknown texts are told apart: digits are a barcode, a scan is never a name', async () => {
    const { server, search } = searching((fake) => fake.on('GET', SCAN, unknown).on('GET', PRODUCTS, listed()));
    await search.search('4001234567893');
    expect(search.unknown.value).toEqual({ text: '4001234567893', isBarcode: true });
    await search.search('quinoa');
    expect(search.unknown.value).toEqual({ text: 'quinoa', isBarcode: false });
    const names = server.requestsTo('GET', PRODUCTS).length;
    await search.scan('MILK-2');
    expect(search.unknown.value).toEqual({ text: 'MILK-2', isBarcode: true });
    expect(server.requestsTo('GET', PRODUCTS)).toHaveLength(names);
  });

  it('FM-QR-2: a label of no product, a product without stock and a failure are said', async () => {
    const { server, choose, search } = searching((fake) => fake.on('GET', SCAN, () => problemResponse(404, 'LABEL_NOT_FOUND', 'Unknown label.')));
    await search.scan('grocman:p:99');
    expect(search.message.value).toEqual({ text: 'Unknown label.', language: 'en' });
    server.on('GET', SCAN, () => jsonResponse({}));
    await search.scan('grocman:x:1');
    expect(search.message.value).toMatchObject({ key: 'web.booking.product.otherCode' });
    server.on('GET', SCAN, () => jsonResponse({ product: product(5, 'Salt', false) }));
    await search.scan('grocman:p:5');
    expect(search.message.value).toEqual({ key: 'web.booking.product.notTracked', args: ['Salt'] });
    server.on('GET', SCAN, () => problemResponse(500, 'INTERNAL_ERROR', 'Oops.'));
    await search.scan('grocman:p:5');
    expect(search.message.value).toEqual({ key: 'web.booking.product.failed' });
    expect(choose).not.toHaveBeenCalled();
    search.clear();
    expect(search.message.value).toBeUndefined();
  });

  it('W05: a product just created is taken by its id, unless no stock is kept for it', async () => {
    const { server, choose, search } = searching((fake) => fake.on('GET', `${PRODUCTS}/9`, () => jsonResponse(product(9, 'Quinoa'))));
    await search.take(9);
    expect(choose).toHaveBeenCalledExactlyOnceWith({ id: 9, name: 'Quinoa', stockUnit: GRAM });
    server.on('GET', `${PRODUCTS}/9`, () => jsonResponse(product(9, 'Quinoa', false)));
    await search.take(9);
    expect(search.message.value).toMatchObject({ args: ['Quinoa'] });
  });

  it('W00.4: only the latest text counts', async () => {
    const answers: (() => void)[] = [];
    const { choose, search } = searching((fake) => fake.on('GET', SCAN, (request) => new Promise((resolve) => {
      const name = new URL(request.url).searchParams.get('code') ?? '';
      answers.push(() => resolve(jsonResponse({ product: product(answers.length, name) })));
    })));
    const first = search.scan('first-1');
    const second = search.scan('second-2');
    await vi.waitFor(() => expect(answers).toHaveLength(2));
    answers.forEach((answer) => answer());
    await Promise.all([first, second]);
    expect(choose.mock.calls.map(([chosen]: ChosenProduct[]) => chosen?.name)).toEqual(['second-2']);
    expect(search.busy.value).toBe(false);
  });

  it('FM-QR-2: a code read apart from a search: product, unknown, refused; without an answer it throws', async () => {
    const { server } = searching((fake) => fake.on('GET', SCAN, () => jsonResponse({ product: product(2, 'Flour') })));
    expect(await resolveCode('4001234567893', 'en')).toEqual({ product: { id: 2, name: 'Flour', stockUnit: GRAM } });
    server.on('GET', SCAN, unknown);
    expect(await resolveCode('4001234567893', 'en')).toEqual({ isUnknown: true });
    server.on('GET', SCAN, () => problemResponse(400, 'INVALID', 'No code.'));
    expect(await resolveCode('x', 'en')).toMatchObject({ refused: { text: 'No code.', language: 'en' }, isBadCode: true });
    server.on('GET', SCAN, () => problemResponse(500, 'INTERNAL_ERROR', 'Broken.'));
    await expect(resolveCode('x', 'en')).rejects.toMatchObject({ status: 500 });
  });
});
