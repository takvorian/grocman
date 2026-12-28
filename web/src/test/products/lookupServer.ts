import type {
  BarcodeCreateRequest, LookupAttemptResponse, LookupResponse, LookupSourceResponse, ProductResponse, ProductSuggestionResponse, UnitRef,
} from '@/api';
import { comparisonKey } from '@/shared/list';
import { jsonResponse, type FakeServer } from '@/test/fakeServer';
import { invalid, problem, refusedVersion, replaceProperties } from '@/test/masterData/masterDataServer';
import { barcodeKey } from './barcodesServer';
import { PRODUCTS_PATH, type ProductsState, type StoredProduct } from './productsServer';

/**
 * Test support only: the barcode lookup of the backend (BarcodeLookupController, ProductLookupController,
 * LookupTakeoverService) as a stand-in for `FakeServer`, and the creation of a product together with its barcodes. Codes
 * and the order of the checks are those of the backend.
 */
export const LOOKUP_PATH = '/api/v1/barcode-lookup';

type PictureProblem = 'LOOKUP_PICTURE_NOT_LOADED' | 'LOOKUP_PICTURE_UNUSABLE';

export interface LookupState {
  /** What the service knows, by barcode. */
  known: Map<string, ProductSuggestionResponse>;
  /** The other answers of the services, by barcode; else one service that does not know it. */
  attempts: Map<string, LookupAttemptResponse[]>;
  /** No service is active. */
  noService: boolean;
  /** Why the picture of a barcode cannot be taken over. */
  pictureProblems: Map<string, PictureProblem>;
  /** The origins recorded: product and barcode. */
  sources: { productId: number; code: string }[];
  /** The same for the pictures. */
  pictures: { productId: number; code: string }[];
}

const SERVICE = 'Open Food Facts';
/** 5 March in the time zone of the installation. */
const TAKEN_AT = '2026-03-04T23:30:00Z';
export const GRAMS: UnitRef = { id: 1, name: 'Gram', namePlural: 'Grams', abbreviation: 'g', decimals: 0, kind: 'WEIGHT' };
export const MILLILITRES: UnitRef = { id: 3, name: 'Millilitre', namePlural: 'Millilitres', abbreviation: 'ml', decimals: 0, kind: 'VOLUME' };

/** The last of 13 digits (GS1). */
export function article(twelveDigits: string): string {
  const sum = [...twelveDigits].reduce((total, digit, index) => total + Number(digit) * (index % 2 === 0 ? 1 : 3), 0);
  return `${twelveDigits}${(10 - (sum % 10)) % 10}`;
}

/** `ScannedCode.articleNumber`: 8, 12, 13 or 14 digits with a valid check digit. */
function isArticleNumber(code: string): boolean {
  if (!/^(\d{8}|\d{12,14})$/.test(code)) {
    return false;
  }
  const digits = [...code.padStart(14, '0')].map(Number);
  return digits.reduce((total, digit, index) => total + digit * (index % 2 === 0 ? 3 : 1), 0) % 10 === 0;
}

export const CHOCOLATE = article('400000000001');
export const JUICE = article('400000000002');
export const UNKNOWN = article('400000000009');

/** Everything a service can say, of a product in grams; the picture's address is never requested by the web. */
export const chocolate = (): ProductSuggestionResponse => ({
  name: 'Milk chocolate', brand: 'Example Brand', contentText: '100 g', content: { amount: 100, unit: GRAMS },
  category: 'Chocolates', productGroup: { id: 2, name: 'Bread' },
  nutrition: { reference: { amount: 100, unit: GRAMS }, statedReference: 'PER_100_G', energyKcal: 535, fat: 30, saturatedFat: 18, carbohydrates: 58,
    sugar: 57, protein: 6.5, salt: 0.3 },
  pictureAddress: 'https://images.example.org/chocolate.jpg',
  source: { service: SERVICE, productAddress: `https://food.example.org/product/${CHOCOLATE}`,
    dataLicence: { name: 'ODbL 1.0', address: 'https://licences.example.org/odbl' },
    pictureLicence: { name: 'CC BY-SA 3.0', address: 'https://licences.example.org/by-sa' } },
});

/** A drink whose service states its values per 100 g (D41 k), without group, picture and pages. */
export const juice = (): ProductSuggestionResponse => ({
  name: 'Apple juice', contentText: '1 l', content: { amount: 1000, unit: MILLILITRES },
  nutrition: { reference: { amount: 100, unit: MILLILITRES }, statedReference: 'PER_100_G', energyKcal: 46, sugar: 10 },
  source: { service: SERVICE },
});

/** The products a name reminds of; the backend's measure of similarity is not needed here. */
function similar(products: readonly StoredProduct[], name: string): { id: number; name: string }[] {
  const words = comparisonKey(name).split(' ');
  return products.filter((product) => product.active && words.includes(comparisonKey(product.name)))
    .map(({ id, name: own }) => ({ id, name: own }));
}

export function installLookupServer(server: FakeServer, state: ProductsState): LookupState {
  const lookup: LookupState = {
    known: new Map([[CHOCOLATE, chocolate()], [JUICE, juice()]]), attempts: new Map(), noService: false,
    pictureProblems: new Map(), sources: [], pictures: [],
  };
  const barcodeWith = (code: string) => state.barcodes.find(({ barcode }) => barcodeKey(barcode) === barcodeKey(code));
  const LOOKUP = new RegExp(`^${LOOKUP_PATH}/([^/]+)$`);
  const TAKEOVER = (part: string) => new RegExp(`^${PRODUCTS_PATH}/(\\d+)/lookup-${part}$`);

  server.on('GET', LOOKUP, (_request, match) => {
    const code = decodeURIComponent(match[1] ?? '').replaceAll(/\s/g, '');
    if (/^(grocman|grcy):/i.test(code)) {
      return invalid({ field: 'code', code: 'BARCODE_IS_LABEL' });
    }
    const answer = (found: Omit<LookupResponse, 'code' | 'similarProducts' | 'attempts'>
      & Partial<Pick<LookupResponse, 'similarProducts' | 'attempts'>>) =>
      jsonResponse({ code, similarProducts: [], attempts: [], ...found });
    const owner = state.products.find(({ id }) => id === barcodeWith(code)?.productId);
    if (owner !== undefined) {
      return answer({ status: 'KNOWN', product: { id: owner.id, name: owner.name } });
    }
    if (!isArticleNumber(code)) {
      return answer({ status: 'NOT_SEARCHABLE' });
    }
    if (lookup.noService) {
      return answer({ status: 'NO_SERVICE' });
    }
    const suggestion = lookup.known.get(code);
    const attempts = lookup.attempts.get(code)
      ?? [{ service: SERVICE, result: suggestion === undefined ? 'NOT_FOUND' : 'FOUND', cached: false }];
    if (suggestion !== undefined) {
      return answer({ status: 'FOUND', suggestion, attempts, similarProducts: similar(state.products, suggestion.name) });
    }
    return answer({ status: attempts.some(({ result }) => result === 'FAILED') ? 'UNAVAILABLE' : 'NOT_FOUND', attempts });
  });

  /** `LookupTakeoverService`: the barcode is one of the product and can be looked up; then the service is asked. */
  function takeover(match: RegExpExecArray, code: string): StoredProduct | Response {
    const product = state.products.find(({ id }) => id === Number(match[1]));
    if (product === undefined) {
      return problem(404, 'NOT_FOUND');
    }
    if (barcodeWith(code)?.productId !== product.id) {
      return invalid({ field: 'code', code: 'BARCODE_NOT_OF_PRODUCT' });
    }
    if (!isArticleNumber(code)) {
      return invalid({ field: 'code', code: 'BARCODE_NOT_SEARCHABLE' });
    }
    return lookup.known.has(code) ? product : problem(422, 'LOOKUP_NOT_FOUND');
  }

  server.on('PUT', TAKEOVER('picture'), async (request, match) => {
    const { code, version } = await request.json() as { code: string; version?: number };
    const product = takeover(match, code);
    if (product instanceof Response) {
      return product;
    }
    const failure = lookup.known.get(code)?.pictureAddress === undefined ? 'LOOKUP_WITHOUT_PICTURE'
      : lookup.pictureProblems.get(code);
    const refusal = failure === undefined ? refusedVersion(version, product) : problem(422, failure);
    if (refusal !== undefined) {
      return refusal;
    }
    state.nextId += 1;
    replaceProperties(product, { pictureFileId: state.nextId });
    lookup.pictures = [...lookup.pictures.filter(({ productId }) => productId !== product.id), { productId: product.id, code }];
    return jsonResponse({ version: product.version, pictureFileId: product.pictureFileId });
  });
  server.on('PUT', TAKEOVER('source'), async (request, match) => {
    const { code, fromProductId } = await request.json() as { code?: string; fromProductId?: number };
    if (code === undefined && fromProductId === undefined) {
      return invalid({ field: 'code', code: 'REQUIRED' });
    }
    const product = code === undefined ? copied(match, fromProductId) : takeover(match, code);
    if (product instanceof Response) {
      return product;
    }
    const origin = code ?? lookup.sources.find(({ productId }) => productId === fromProductId)?.code;
    if (origin !== undefined) {
      lookup.sources = [...lookup.sources.filter(({ productId }) => productId !== product.id),
        { productId: product.id, code: origin }];
    }
    return sourcesOf(product.id);
  });

  /** `LookupSourceService.copyData`: both products exist. */
  function copied(match: RegExpExecArray, fromProductId: number | undefined): StoredProduct | Response {
    const find = (wanted: number | undefined) => state.products.find(({ id }) => id === wanted);
    return find(Number(match[1])) === undefined ? problem(404, 'NOT_FOUND')
      : find(fromProductId) === undefined ? invalid({ field: 'fromProductId', code: 'UNKNOWN_ID' })
        : find(Number(match[1])) as StoredProduct;
  }
  /** What the service said, the data first. */
  function sourcesOf(id: number): Response {
    const entry = (part: LookupSourceResponse['part']) => ({ productId, code }: { productId: number; code: string }) => {
      const source = lookup.known.get(code)?.source;
      const licence = part === 'DATA' ? source?.dataLicence : source?.pictureLicence;
      return productId !== id || source === undefined ? [] : [{ barcode: code, part, service: source.service,
        takenAt: TAKEN_AT, ...(source.productAddress === undefined ? {} : { productAddress: source.productAddress }),
        ...(licence === undefined ? {} : { licence }) }];
    };
    const content: LookupSourceResponse[] = [...lookup.sources.flatMap(entry('DATA')), ...lookup.pictures.flatMap(entry('PICTURE'))];
    return jsonResponse({ content, page: 0, size: Math.max(1, content.length), totalElements: content.length });
  }
  server.on('GET', new RegExp(`^${PRODUCTS_PATH}/(\\d+)/lookup-sources$`), (_request, match) => {
    const id = Number(match[1]);
    return state.products.some((product) => product.id === id) ? sourcesOf(id) : problem(404, 'NOT_FOUND');
  });
  installCreationWithBarcodes(server, state);
  return lookup;
}

/** `ProductService.create` with barcodes: all of it or nothing, errors on `barcodes[i].…`. */
function installCreationWithBarcodes(server: FakeServer, state: ProductsState): void {
  const create = server.handlerFor('POST', PRODUCTS_PATH);
  server.on('POST', PRODUCTS_PATH, async (request) => {
    const { barcodes, ...product } = await request.json() as { barcodes?: BarcodeCreateRequest[] };
    const answer = await create(new Request(request.url, { method: 'POST', body: JSON.stringify(product) }));
    if (!answer.ok || barcodes === undefined) {
      return answer;
    }
    const { id } = await answer.clone().json() as ProductResponse;
    for (const [index, barcode] of barcodes.entries()) {
      const path = `${PRODUCTS_PATH}/${id}/barcodes`;
      const added = await server.handlerFor('POST', path)(
        new Request(new URL(path, request.url), { method: 'POST', body: JSON.stringify(barcode) }));
      if (!added.ok) {
        state.products.splice(state.products.findIndex((entry) => entry.id === id), 1);
        state.barcodes.splice(0, state.barcodes.length, ...state.barcodes.filter(({ productId }) => productId !== id));
        const refusal = await added.json() as { errors?: { field: string }[] };
        const errors = refusal.errors?.map((error) => ({ ...error, field: `barcodes[${index}].${error.field}` }));
        return new Response(JSON.stringify({ ...refusal, errors }), { status: added.status, headers: added.headers });
      }
    }
    return answer;
  });
}

