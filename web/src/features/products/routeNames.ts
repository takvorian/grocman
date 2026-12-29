/** The routes of the products (W04); `products` is the entry of the navigation table. */
export const ProductsRoute = {
  LIST: 'products',
  NEW: 'productNew',
  COPY: 'productCopy',
  DETAIL: 'product',
  BULK: 'productBulk',
} as const;

/** W04.1: the tabs of a product as the address names them, `/products/7?tab=barcodes`; the first goes without. */
export const ProductTabName = {
  DATA: 'data',
  CONVERSIONS: 'conversions',
  BARCODES: 'barcodes',
  TRANSITIONS: 'transitions',
  STOCK: 'stock',
  PRICES: 'prices',
  JOURNAL: 'journal',
  QR_CODE: 'qrCode',
} as const;

/** The hash of the address that leads to the purchase unit in the master data. */
export const PURCHASE_UNIT_HASH = '#purchase-unit';
