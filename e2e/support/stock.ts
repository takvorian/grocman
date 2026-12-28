import { randomUUID } from 'node:crypto';
import type { Api } from './api';
import type { NamedRecord, Unit } from './masterData';

/** A purchase as a household would book it: an amount of a product, put somewhere. Dates are `YYYY-MM-DD`. */
export interface Purchase {
  amount: number;
  unit: Unit;
  location: NamedRecord;
  /** Of the whole amount. */
  price?: number;
  store?: NamedRecord;
  dueDate?: string;
  purchasedOn?: string;
}

interface StockEntry {
  id: number;
  version: number;
}

/** What `GET /booking-types` says about the keys of a booking. */
interface BookingType {
  bookingType: string;
  keys: NamedRecord[];
}

/** Stock a test needs but is not about: booked through the API, always for products of the test's own. */
export class Stock {
  constructor(private readonly api: Api) {}

  /** The entry it makes. */
  async purchase(product: NamedRecord, { unit, location, store, ...line }: Purchase): Promise<StockEntry> {
    const { entries } = await this.send<{ entries: StockEntry[] }>('purchases', { lines: [{ ...line,
      productId: product.id, unit: String(unit.id), locationId: location.id,
      ...(store === undefined ? {} : { storeId: store.id }) }] });
    const [entry] = entries;
    if (entry === undefined) {
      throw new Error(`The purchase of "${product.name}" made no stock entry`);
    }
    return entry;
  }

  /** Taken in the order "use first" (FM-S-4). */
  async consume(product: NamedRecord, amount: number, unit: Unit): Promise<void> {
    await this.send('consumptions', { lines: [{ productId: product.id, amount, unit: String(unit.id) }] });
  }

  async spoil(entry: StockEntry, amount: number, unit: Unit, reason: NamedRecord): Promise<void> {
    await this.send('spoilages', { keyId: reason.id,
      lines: [{ stockEntryId: entry.id, amount, unit: String(unit.id) }] });
  }

  /** The key of this name that a booking of this type can have (FM-K-2). */
  async keyFor(bookingType: 'SPOIL' | 'INVENTORY', name: string): Promise<NamedRecord> {
    const { content } = await this.api.get<{ content: BookingType[] }>('/booking-types');
    const key = content.find((entry) => entry.bookingType === bookingType)?.keys.find((one) => one.name === name);
    if (key === undefined) {
      throw new Error(`The installation has no key "${name}" for ${bookingType}`);
    }
    return key;
  }

  /** FM-BK-6: every booking has a key of its own, so that none is booked twice. */
  private send<T>(what: string, request: unknown): Promise<T> {
    return this.api.post(`/stock/${what}`, request, { 'Idempotency-Key': randomUUID() });
  }
}
