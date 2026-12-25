import type { Api } from './api';
import { uniqueMark, uniqueName } from './unique';

export interface NamedRecord {
  id: number;
  name: string;
}

export interface Unit extends NamedRecord {
  abbreviation: string;
}

export type UnitKind = 'WEIGHT' | 'VOLUME' | 'COUNT' | 'PACKAGE' | 'KITCHEN';

/** Master data a test needs but is not about: created through the API, with names of its own. */
export class MasterData {
  constructor(private readonly api: Api) {}

  unit(name: string, kind: UnitKind): Promise<Unit> {
    const own = uniqueName(name);
    return this.api.post('/units', { name: own, namePlural: own, abbreviation: `u${uniqueMark()}`, kind, decimals: 0,
      active: true });
  }

  location(name: string): Promise<NamedRecord> {
    return this.api.post('/locations', { name: uniqueName(name), type: 'NORMAL', active: true });
  }

  productGroup(name: string): Promise<NamedRecord> {
    return this.api.post('/product-groups', { name: uniqueName(name), active: true });
  }

  store(name: string): Promise<NamedRecord> {
    return this.api.post('/stores', { name: uniqueName(name), color: '#336699', active: true });
  }

  /** The name is taken as it is, so that a test can choose what a search finds. */
  product(name: string, stockUnit: Unit, fields: { minStockAmount?: number } = {}): Promise<NamedRecord> {
    return this.api.post('/products', { ...fields, name, stockUnitId: stockUnit.id });
  }

  async barcode(product: NamedRecord, barcode: string): Promise<void> {
    await this.api.post(`/products/${product.id}/barcodes`, { barcode });
  }
}
