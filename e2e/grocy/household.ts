import type { GrocyRow, Tables } from './recordings.ts';

/**
 * The households of the stand-in (server.ts), each at an address of its own:
 *
 *   /                          the recorded one
 *   /households/<mark>         the recorded one and, beside it, a few records of its own whose names carry the mark
 *   /households/<mark>/later   the same household after its owner has changed the records of its own, and after the
 *                              files of all its pictures were lost: whoever fetches one is told so
 *   /households/<mark>/empty   the later one after everything in stock was used up, the recorded stock too
 *
 * The mark is made by the test, so nothing a household adds was ever imported before, however often the tests have run
 * against the same installation. The recorded rows are the same everywhere: no test changes what another one expects.
 */
export type State = 'first' | 'later' | 'empty';

/** 10 hexadecimal digits: `uniqueMark()` of support/unique.ts. */
const PATH = /^\/households\/([0-9a-f]{10})(?:\/(later|empty))?$/;
const HEXADECIMAL = 16;
/** So many digits of the mark make the numbers of its rows, far above the recorded ones. */
const DIGITS_OF_NUMBER = 8;
const ROWS_PER_TABLE = 10;
const FIRST_NUMBER = 1_000_000;

/** Rows of the recorded household that the added ones refer to, or are made like. */
const PIECE = 2;
const CELLAR = 5;
const RECORDED_PICTURE = 'k3vq0honig.png';
/** No picture has this name: the recorded error answers a request for it. */
const MISSING_PICTURE = 'gibt-es-nicht.png';
const PLAIN_PRODUCT = 26;
/** When Grocy has recorded the rows that are made here. */
const RECORDED_AT = '2026-05-04 08:15:00';

export const PIECES_PER_CRATE = 4;
export const CRATES_PER_TRAY = 2;
/** What a client of Grocy can have written in place of an amount. */
export const UNREADABLE_AMOUNT = 'about 3';
/**
 * A unit GrocMan has from its first start (e2e: in English), in which it keeps every tare (FM-CT-2). It has one number
 * in all households, as it is one record in GrocMan: that of another household would count as gone.
 */
export const GRAM = { id: FIRST_NUMBER - 1, name: 'Gram', plural: 'Grams' } as const;
const GRAMS_PER_PIECE = 250;
/** In Grocy a tare is in the stock unit, here the piece. */
const TARE_IN_PIECES = 1.5;
/** After opening and after thawing Grocy reads it like 0: nothing is set (FM-IMP-3). */
const NO_DAYS = -1;
/** What "consume" takes at once, of each of its products. */
export const QUICK_AMOUNT_IN_GROCY = 2;

/** What the records of its own are called, and the numbers of its products in Grocy. */
export function ownRecords(mark: string) {
  const first = FIRST_NUMBER + Number.parseInt(mark.slice(0, DIGITS_OF_NUMBER), HEXADECIMAL) * ROWS_PER_TABLE;
  return {
    unit: { id: first, name: `Crate ${mark}`, plural: `Crates ${mark}` },
    location: { id: first, name: `Larder ${mark}` },
    store: { id: first, name: `Farm shop ${mark}` },
    group: { id: first, name: `Preserves ${mark}` },
    /** Called and described otherwise later. */
    renamed: { id: first, name: `Muesli ${mark}`, laterName: `Crunchy muesli ${mark}`, description: 'With raisins',
      laterDescription: 'Without raisins' },
    /** Always the same in Grocy, which knows its tare and what one piece weighs. */
    steady: { id: first + 1, name: `Cocoa ${mark}` },
    /** Always the same in Grocy; for a test that creates a product of this name in GrocMan first. */
    known: { id: first + 2, name: `Rapeseed oil ${mark}` },
    /** Deleted later. */
    gone: { id: first + 3, name: `Cinnamon ${mark}` },
    /** Only there later. */
    added: { id: first + 4, name: `Mustard ${mark}` },
    /** Barcodes of the steady product. */
    barcodes: {
      /** Its content is that of the purchase unit, in pieces. */
      crate: { id: first, code: `CRATE-${mark}`, note: `Blue label ${mark}` },
      /** Its content is some of the purchase unit. */
      tray: { id: first + 1, code: `TRAY-${mark}` },
      unsized: { id: first + 2, code: `SACK-${mark}` },
      /** GrocMan allows no slash. */
      refused: { id: first + 3, code: `BOX/${mark}` },
    },
    /** Stock, which later is as `later` says; without that it stays as it is. */
    stock: {
      /** Of the steady product. */
      followed: { id: first, amount: 10, later: { amount: 8, due: '2031-06-30' } },
      drawn: { id: first + 1, amount: 6, later: { amount: 3 } },
      /** Of the renamed product. */
      kept: { id: first + 2, amount: 5 },
      usedUp: { id: first + 3, amount: 7 },
      /** Of the known product: of one the amount can no longer be read later, the other one is gone. */
      unreadable: { id: first + 4, amount: 4, later: { amount: UNREADABLE_AMOUNT } },
      missing: { id: first + 5, amount: 2 },
      /** Of the added product, only there later. */
      added: { id: first + 6, amount: 12 },
    },
  } as const;
}

/** The mark and the state a path stands for; `undefined` for no household. */
export function householdAt(path: string): { mark: string; state: State } | 'recorded' | undefined {
  if (path === '') {
    return 'recorded';
  }
  const [, mark, state = 'first'] = PATH.exec(path) ?? [];
  return mark === undefined ? undefined : { mark, state: state as State };
}

/** The path of a household; the recorded one has none. */
export function pathOf(mark: string, state: State): string {
  return `/households/${mark}${state === 'first' ? '' : `/${state}`}`;
}

/** Whether the files of its pictures are there. */
export function hasPictures(state: State): boolean {
  return state === 'first';
}

/** The stock of its own; dates so far away that none of it is ever reported as expiring. */
function ownStock(mark: string, state: State): GrocyRow[] {
  const { location, store, renamed, steady, known, added, stock } = ownRecords(mark);
  const { followed, drawn, kept, usedUp, unreadable, missing } = stock;
  const isLater = state !== 'first';
  const entry = (row: { id: number; amount: number; later?: { amount: number | string; due?: string } },
    product: number, due: string, others: Record<string, unknown> = {}): GrocyRow => ({ id: row.id,
    product_id: product, amount: isLater && row.later !== undefined ? row.later.amount : row.amount,
    best_before_date: isLater ? row.later?.due ?? due : due, purchased_date: '2026-05-04',
    stock_id: `${mark}-${row.id}`, price: null, open: 0, opened_date: null, row_created_timestamp: RECORDED_AT,
    location_id: location.id, shopping_location_id: null, note: null, ...others });
  const always = [
    entry(followed, steady.id, '2031-05-31', { price: 0.5, shopping_location_id: store.id,
      ...(isLater ? { location_id: CELLAR } : {}) }),
    entry(drawn, steady.id, '2031-04-30', { price: 0.75, open: 1, opened_date: '2026-06-01' }),
    entry(kept, renamed.id, '2031-03-31'),
    entry(unreadable, known.id, '2031-02-28'),
  ];
  return isLater ? [...always, entry(stock.added, added.id, '2031-01-31', { price: 0.25 })]
    : [...always, entry(usedUp, renamed.id, '2031-07-31', { price: 1.5 }), entry(missing, known.id, '2031-08-31')];
}

function ownBarcodes(mark: string): GrocyRow[] {
  const { unit, store, steady, barcodes } = ownRecords(mark);
  const { crate, tray, unsized, refused } = barcodes;
  const barcode = ({ id, code, note = null }: { id: number; code: string; note?: string | null },
    amount: number | null, of: number | null, others: Record<string, unknown> = {}): GrocyRow => ({ id,
    product_id: steady.id, barcode: code, qu_id: of, amount, shopping_location_id: null, last_price: null,
    row_created_timestamp: RECORDED_AT, note, ...others });
  return [barcode(crate, PIECES_PER_CRATE, PIECE, { shopping_location_id: store.id }),
    barcode(tray, CRATES_PER_TRAY, unit.id), barcode(unsized, null, null), barcode(refused, 1, unit.id)];
}

/** The tables of a household, made from the recorded ones. */
export function tablesOf(recorded: Tables, mark: string, state: State): Tables {
  const { unit, location, store, group, renamed, steady, known, gone, added } = ownRecords(mark);
  const plain = (recorded.get('products') ?? []).find(({ id }) => id === PLAIN_PRODUCT);
  const product = (own: { id: number; name: string; description?: string }): GrocyRow => ({ ...plain, ...own,
    product_group_id: group.id, location_id: location.id, shopping_location_id: store.id,
    qu_id_stock: PIECE, qu_id_purchase: unit.id, qu_id_consume: PIECE, qu_id_price: PIECE,
    quick_consume_amount: QUICK_AMOUNT_IN_GROCY,
    // A minimum stock would be reported as missing at the bell, which other tests look at.
    min_stock_amount: 0,
    // A tare of 0 needs no way to grams.
    ...(own.id === renamed.id ? { enable_tare_weight_handling: 1, tare_weight: 0 } : {}),
    ...(own.id === known.id ? { picture_file_name: MISSING_PICTURE } : {}),
    ...(own.id === steady.id ? { picture_file_name: RECORDED_PICTURE,
      enable_tare_weight_handling: 1, tare_weight: TARE_IN_PIECES,
      default_best_before_days_after_open: NO_DAYS, default_best_before_days_after_thawing: NO_DAYS } : {}) });
  const named = (table: string, { id, name }: { id: number; name: string }, others: Record<string, unknown> = {}):
    GrocyRow => ({ ...recorded.get(table)?.[0], id, name, description: null, ...others });
  const conversion = (id: number, from: number, to: number, factor: number, of: number | null = null): GrocyRow =>
    ({ ...recorded.get('quantity_unit_conversions')?.[0], id, from_qu_id: from, to_qu_id: to, factor,
      product_id: of });
  const own: Record<string, GrocyRow[]> = {
    quantity_units: [named('quantity_units', unit, { name_plural: unit.plural }),
      named('quantity_units', GRAM, { name_plural: GRAM.plural })],
    // Grocy keeps both directions.
    quantity_unit_conversions: [conversion(unit.id, unit.id, PIECE, PIECES_PER_CRATE),
      conversion(unit.id + 1, PIECE, unit.id, 1 / PIECES_PER_CRATE),
      conversion(unit.id + 2, PIECE, GRAM.id, GRAMS_PER_PIECE, steady.id),
      conversion(unit.id + 3, GRAM.id, PIECE, 1 / GRAMS_PER_PIECE, steady.id)],
    locations: [named('locations', location, { is_freezer: 0 })],
    shopping_locations: [named('shopping_locations', store)],
    product_groups: [named('product_groups', group)],
    products: (state === 'first'
      ? [{ id: renamed.id, name: renamed.name, description: renamed.description }, steady, known, gone]
      : [{ id: renamed.id, name: renamed.laterName, description: renamed.laterDescription }, steady, known, added])
      .map(product),
    product_barcodes: ownBarcodes(mark),
    stock: ownStock(mark, state),
  };
  return new Map([...recorded].map(([table, rows]) =>
    [table, table === 'stock' && state === 'empty' ? [] : [...rows, ...own[table] ?? []]]));
}
