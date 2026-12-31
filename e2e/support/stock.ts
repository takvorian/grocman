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
  opened?: boolean;
  /** Its tare is proposed unless one is given or left empty on purpose (FM-CT-2). */
  containerType?: NamedRecord;
  tareWeight?: number;
  leaveEmpty?: readonly 'TARE_WEIGHT'[];
}

interface StockEntry {
  id: number;
  version: number;
}

/** What the server keeps of an entry besides what the pages show of it. */
export interface StoredEntry extends StockEntry {
  note?: string;
  dueDate?: string;
  location: NamedRecord;
}

/** What the server says about a booking it has made. */
export interface Booked {
  transaction: {
    /** The instant, as the server has recorded it. */
    occurredAt: string;
    userName: string;
  };
  entries: StockEntry[];
}

/** What `GET /booking-types` says about the keys of a booking. */
interface BookingType {
  bookingType: string;
  keys: NamedRecord[];
}

/** Stock a test needs but is not about: booked through the API, always for products of the test's own. */
export class Stock {
  constructor(private readonly api: Api) {}

  /** The booking, with the entry it makes. */
  async purchase(product: NamedRecord, { unit, location, store, containerType, ...line }: Purchase):
    Promise<Booked & { entry: StockEntry }> {
    const booked = await this.send('purchases', { lines: [{ ...line,
      productId: product.id, unit: String(unit.id), locationId: location.id,
      ...(store === undefined ? {} : { storeId: store.id }),
      ...(containerType === undefined ? {} : { containerTypeId: containerType.id }) }] });
    const [entry] = booked.entries;
    if (entry === undefined) {
      throw new Error(`The purchase of "${product.name}" made no stock entry`);
    }
    return { ...booked, entry };
  }

  /** An entry as it is now. */
  async stored({ id }: StockEntry): Promise<StoredEntry> {
    return await this.api.get(`/stock-entries/${id}`);
  }

  /** Taken in the order "use first" (FM-S-4). */
  async consume(product: NamedRecord, amount: number, unit: Unit): Promise<Booked> {
    return await this.send('consumptions', { lines: [{ productId: product.id, amount, unit: String(unit.id) }] });
  }

  /** All there is of the entry. */
  async useUp(entry: Pick<StockEntry, 'id'>): Promise<Booked> {
    return await this.send('consumptions', { lines: [{ stockEntryId: entry.id }] });
  }

  /** Turns the whole entry into the state its product gets by this action (FM-ST-4). */
  async changeState(entry: StockEntry, action: NamedRecord): Promise<Booked> {
    return await this.send('state-changes', { lines: [{ stockEntryId: entry.id, actionId: action.id }] });
  }

  async spoil(entry: StockEntry, amount: number, unit: Unit, reason: NamedRecord): Promise<Booked> {
    return await this.send('spoilages', { keyId: reason.id,
      lines: [{ stockEntryId: entry.id, amount, unit: String(unit.id) }] });
  }

  /** The key of this name that a booking of this type can have (FM-K-2). */
  async keyFor(bookingType: 'SPOIL' | 'INVENTORY' | 'PURCHASE', name: string): Promise<NamedRecord> {
    const { content } = await this.api.get<{ content: BookingType[] }>('/booking-types');
    const key = content.find((entry) => entry.bookingType === bookingType)?.keys.find((one) => one.name === name);
    if (key === undefined) {
      throw new Error(`The installation has no key "${name}" for ${bookingType}`);
    }
    return key;
  }

  /** FM-BK-6: every booking has a key of its own, so that none is booked twice. */
  private send(what: string, request: unknown): Promise<Booked> {
    return this.api.post(`/stock/${what}`, request, { 'Idempotency-Key': randomUUID() });
  }
}
