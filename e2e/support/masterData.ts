import type { Api } from './api';
import { withProductGroupsAlone } from './exclusive';
import type { Translate } from './texts';
import { uniqueMark, uniqueName } from './unique';

export interface NamedRecord {
  id: number;
  name: string;
}

export interface Unit extends NamedRecord {
  abbreviation: string;
}

export type UnitKind = 'WEIGHT' | 'VOLUME' | 'COUNT' | 'PACKAGE' | 'KITCHEN';
export type LocationType = 'NORMAL' | 'COOLING' | 'FREEZER';
export type ShippedUnit = 'GRAM' | 'KILOGRAM' | 'MILLILITRE' | 'LITRE' | 'PACKAGE';

/** What a product can be created with, as the API names it. */
export interface ProductFields {
  minStockAmount?: number;
  purchaseUnitId?: number;
  labelText?: string;
  description?: string;
  defaultLocationId?: number;
  /** Where opened and chilled stock belongs (FM-P-1). */
  consumeLocationId?: number;
  defaultStoreId?: number;
  defaultDueDays?: number;
  chillMode?: 'DAYS_BEFORE_DUE' | 'DAYS_AFTER_PURCHASE';
  chillDays?: number;
  /** FM-BK-12: `false` asks before it goes into a freezer. */
  freezable?: boolean;
  dueDaysAfterFreezing?: number;
  /** FM-P-3: `false` books nothing in or out. */
  stockTracked?: boolean;
}

/** FM-CT-1. */
export interface ContainerType extends NamedRecord {
  version: number;
  tareWeight: number;
  active: boolean;
}

/** What a package with a barcode holds. */
export interface Content {
  amount: number;
  unit: Unit;
}

/** Master data a test needs but is not about: created through the API, with names of its own. */
export class MasterData {
  constructor(private readonly api: Api, private readonly shippedText: Translate) {}

  unit(name: string, kind: UnitKind): Promise<Unit> {
    const own = uniqueName(name);
    return this.api.post('/units', { name: own, namePlural: own, abbreviation: `u${uniqueMark()}`, kind, decimals: 0,
      active: true });
  }

  /** A unit of the installation (FM-U-7), to use but never to change. */
  async shippedUnit(unit: ShippedUnit): Promise<Unit> {
    const name = this.shippedText(`common.unitName.${unit}`);
    const found = (await this.api.getAll<Unit>('/units')).find((entry) => entry.name === name);
    if (found === undefined) {
      throw new Error(`The installation has no unit "${name}"`);
    }
    return found;
  }

  /** 1 `from` = `factor` `to`, for every product. */
  async globalConversion(from: Unit, factor: number, to: Unit): Promise<void> {
    await this.api.post('/unit-conversions', { fromUnitId: from.id, factor, toUnitId: to.id });
  }

  /** 1 `from` = `factor` `to`, for this product alone. */
  async conversionOf(product: NamedRecord, from: Unit, factor: number, to: Unit): Promise<void> {
    await this.api.post('/unit-conversions', { productId: product.id, fromUnitId: from.id, factor, toUnitId: to.id });
  }

  location(name: string, type: LocationType = 'NORMAL'): Promise<NamedRecord> {
    return this.api.post('/locations', { name: uniqueName(name), type, active: true });
  }

  containerType(name: string, tareWeight: number): Promise<ContainerType> {
    return this.api.post('/container-types', { name: uniqueName(name), tareWeight, active: true });
  }

  productGroup(name: string): Promise<NamedRecord> {
    return withProductGroupsAlone(() => this.api.post('/product-groups', { name: uniqueName(name), active: true }));
  }

  store(name: string): Promise<NamedRecord> {
    return this.api.post('/stores', { name: uniqueName(name), color: '#336699', active: true });
  }

  /** The name is taken as it is, so that a test can choose what a search finds. */
  product(name: string, stockUnit: Unit, fields: ProductFields = {}): Promise<NamedRecord> {
    return this.api.post('/products', { ...fields, name, stockUnitId: stockUnit.id });
  }

  /** FM-P-8: an inactive product is kept, but no longer offered. */
  async setActive({ id }: NamedRecord, active: boolean): Promise<void> {
    const { version } = await this.api.get<{ version: number }>(`/products/${id}`);
    await this.api.patch('/products', { products: [{ id, version, active }] });
  }

  async barcode(product: NamedRecord, barcode: string, content?: Content): Promise<void> {
    await this.api.post(`/products/${product.id}/barcodes`, { barcode,
      ...(content === undefined ? {} : { amount: content.amount, unitId: content.unit.id }) });
  }
}
