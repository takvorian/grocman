import { expect } from '@playwright/test';
import { GROCY_KEY } from '../grocy/server.ts';
import type { Api } from './api';
import { IMPORT_MILLISECONDS, withNotificationsAlone, withProductGroupsAlone } from './exclusive';
import { Household, presentIn, type Hint, type LastOrigins, type Situation, type Stage } from './household';
import { importedStock, type StockSituation } from './importedStock';
import type { NamedRecord, Unit } from './masterData';
import type { Stock } from './stock';
import type { Translate } from './texts';

export { GROCY_KEY };

const ADDRESS_SETTING = 'import.grocyAddress';
/** Stock that is only there to be there is never reported as expiring. */
const FAR_OFF = '2099-12-31';
/** Less than any minimum stock of a household. */
const TOO_LITTLE = 1;
/** What is under way at the end of a test, and what may have to be waited for before it: not part of its time. */
export const SETTLING_MILLISECONDS = 6 * IMPORT_MILLISECONDS;

export interface Question {
  key: string;
  code: string;
  recordName: string;
  text: string;
  required: boolean;
  proposal?: string;
  answeredBefore: boolean;
}

export interface Preview {
  sourceAddress: string;
  sourceVersion: string;
  stages: Stage[];
  questions: Question[];
  hints: Hint[];
}

export interface Run {
  id: number;
  status: string;
  scope: string[];
  startedAt: string;
  sourceAddress: string;
  sourceVersion: string;
  warnings: number;
  errors: number;
  stages: Stage[];
}

interface StoredProduct extends NamedRecord {
  stockUnit: Unit;
  defaultLocation?: NamedRecord;
}

/**
 * `last` also after a failure of `action`: what an import brings must not stay in the way of other tests because a
 * check has failed. The failure of the action is what the test reports.
 */
async function always<T>(action: () => Promise<T>, last: () => Promise<void>): Promise<T> {
  let result: T;
  try {
    result = await action();
  } catch (failure) {
    await last().catch((another: unknown) => {
      throw new AggregateError([failure, another], `${String(failure)}\nand afterwards ${String(another)}`);
    });
    throw failure;
  }
  await last();
  return result;
}

/**
 * Asks with the pauses of `expect.poll`, which also ends with the time of the test.
 */
async function poll(what: string, ask: () => Promise<boolean>): Promise<void> {
  await expect.poll(ask, { message: what, timeout: IMPORT_MILLISECONDS }).toBe(true);
}

/**
 * Waits for something the installation needs before another test goes on. The end of the test's time is no reason to
 * leave a mess: then it is asked anew, with the time the clean-up of the test has, until a limit of its own ends it.
 */
async function until(what: string, isSo: () => Promise<boolean>): Promise<void> {
  const deadline = Date.now() + IMPORT_MILLISECONDS;
  while (!await isSo()) {
    if (Date.now() > deadline) {
      throw new Error(`After ${IMPORT_MILLISECONDS} ms it is still not so: ${what}`);
    }
    let failure: unknown;
    const ask = (): Promise<boolean> => isSo().catch((error: unknown) => {
      failure = error;
      throw error;
    });
    await poll(what, ask).catch(() => undefined);
    if (failure !== undefined) {
      throw new Error(`Nobody knows whether ${what}`, { cause: failure });
    }
  }
}

/**
 * D84 r, s: a run notes where the records come from when it saves some that were unknown: from its address, or from two
 * if others were known from elsewhere. A completed run with the master data settles it.
 */
function lastOriginsOf(newestFirst: readonly Run[]): LastOrigins | undefined {
  return newestFirst.toReversed().reduce<LastOrigins | undefined>((last, run) => {
    const address = run.sourceAddress;
    if (run.scope.includes('MASTER_DATA') && run.status.startsWith('COMPLETED')) {
      return { address, areMixed: false };
    }
    // Unlike every other stage it saves each record by itself: nobody can tell from its status what it has saved.
    if (run.stages.some(({ stage, status = '' }) =>
      stage === 'PICTURES' && ['FAILED', 'INTERRUPTED'].includes(status))) {
      throw new Error(`Nobody has said where the records come from after import ${run.id} ended among its pictures`);
    }
    const hasSaved = run.stages.some(({ status, counts }) => status === 'COMPLETED'
      && counts.some(({ created }) => created > 0));
    return hasSaved ? { address, areMixed: last !== undefined && (last.areMixed || last.address !== address) } : last;
  }, undefined);
}

/** The import through the API, for a test that needs its result and is not about the page of the import. */
export class GrocyImports {
  /** What has ended does not change any more, and `before` is asked when no import is under way. */
  private readonly finished = new Map<number, Run>();
  private isSettledLater = false;
  private underWay: Promise<unknown> = Promise.resolve();
  private notSettled: Error | undefined;

  constructor(private readonly api: Api, private readonly stock: Stock,
    private readonly t: Translate) {}

  /** Saves the address and the key of the stand-in (W26.1). */
  async connect({ address }: Household): Promise<void> {
    const known = await this.settings();
    const setting = (key: string, value: string) =>
      ({ key, value, version: known.find((entry) => entry.key === key)?.version });
    await this.api.put('/settings', { settings: [setting(ADDRESS_SETTING, address),
      setting('import.grocyApiKey', GROCY_KEY)] });
  }

  /** The address an import would read from. */
  async address(): Promise<unknown> {
    return (await this.settings()).find(({ key }) => key === ADDRESS_SETTING)?.value;
  }

  /** What the next import finds. Which records are not in its Grocy any more follows from where earlier ones read. */
  async before(): Promise<Pick<Situation, 'present' | 'lastOrigins' | 'origins' | 'stock'>> {
    const runs = await this.runsWithStages();
    const completed = runs.map(({ sourceAddress, stages }) => ({ sourceAddress,
      stages: stages.filter(({ status }) => status === 'COMPLETED').map(({ stage }) => stage) }));
    return { present: await presentIn(this.api), lastOrigins: lastOriginsOf(runs),
      origins: Household.originsOf(completed), stock: await this.stockSituation(runs) };
  }

  private async stockSituation(runs: readonly Run[]): Promise<StockSituation> {
    const hasImported = runs.some(({ stages }) => stages.some(({ stage, status, counts }) =>
      stage === 'STOCK' && status === 'COMPLETED' && counts.some(({ created }) => created > 0)));
    const inStock = (await this.api.getAll<{ product: NamedRecord }>('/stock-entries', { open: true }))
      .map(({ product }) => product.name);
    // The newest last: what it says of an entry counts.
    const prices = new Map(runs.toReversed()
      .filter(({ stages }) => stages.some(({ stage, status }) => stage === 'STOCK' && status === 'COMPLETED'))
      .flatMap(({ sourceAddress }) => Household.at(sourceAddress).stock.map(({ id, price }) => [id, price] as const)));
    return { present: await importedStock(this.api), prices,
      ...(hasImported ? {} : { alreadyThere: new Set(inStock) }) };
  }

  /** The newest first; the list says nothing about their stages. */
  runs(): Promise<Omit<Run, 'stages'>[]> {
    return this.api.getAll('/imports/runs', { sort: 'startedAt,desc' });
  }

  private async runsWithStages(): Promise<Run[]> {
    const runs: Run[] = [];
    for (const { id } of await this.runs()) {
      const run = this.finished.get(id) ?? await this.run(id);
      runs.push(run);
      this.finished.set(id, run);
    }
    return runs;
  }

  run(id: number): Promise<Run> {
    return this.api.get(`/imports/runs/${id}`);
  }

  /** Everything a run has said (FM-IMP-5). */
  messages(id: number): Promise<Hint[]> {
    return this.api.getAll(`/imports/runs/${id}/messages`);
  }

  /**
   * Imports the household with the proposed answers, inside `withImportsAlone`. Preview and run do and say what follows
   * from the household and the situation.
   */
  async import(household: Household, situation: Situation): Promise<{ preview: Preview; run: Run }> {
    const request = { scope: situation.scopes ?? ['MASTER_DATA'], behaviour: situation.behaviour };
    const preview = await this.preview(household, request);
    household.expectPreview(preview, situation, this.t);
    return await this.alone(household, async () => {
      const run = await this.carryOut(request, preview);
      expect(run, `import ${run.id}`)
        .toMatchObject({ errors: 0, status: expect.stringMatching(/^COMPLETED/), sourceAddress: household.address });
      household.expectRun(run, await this.messages(run.id), situation, this.t);
      return { preview, run };
    });
  }

  /** Of this household: another address in the answer than the one just saved is said as that, not as wrong counts. */
  private async preview(household: Household, request: object): Promise<Preview> {
    await this.connect(household);
    const preview = await this.api.post<Preview>('/imports/grocy/preview', request);
    expect(preview.sourceAddress, 'the address the preview has read, after another one was saved')
      .toBe(household.address);
    return preview;
  }

  /** With the proposed answers. */
  private async carryOut(request: object, { questions }: Preview): Promise<Run> {
    const answers = questions.flatMap(({ key, proposal }) =>
      (proposal === undefined ? [] : [{ key, answer: proposal }]));
    const { id } = await this.api.post<Run>('/imports/grocy/run', { ...request, answers });
    await this.ended();
    return await this.run(id);
  }

  /**
   * One run, from its start until nothing of it can come up in another test: it creates product groups, products with
   * a minimum stock, and stock that is due. The comparison of the whole stock, a minute after the start of the
   * application and then every hour, would report them at a moment nobody knows, and push what another test expects
   * out of the bell (W00.5). So everything is settled before the notifications belong to somebody else again, also
   * when a check has failed since the start; an import still under way has ended by then.
   */
  async alone<T>(household: Household, run: () => Promise<T>): Promise<T> {
    return await this.settledAfter(household, () =>
      withProductGroupsAlone(() => always(run, () => this.ended())));
  }

  /**
   * Several runs that belong together, and what a test does between them: the notifications are its own meanwhile, and
   * only afterwards everything is settled. The product groups are free between the runs.
   */
  async settledAfter<T>(household: Household, action: () => Promise<T>): Promise<T> {
    if (this.isSettledLater) {
      return await action();
    }
    this.isSettledLater = true;
    const result = withNotificationsAlone(() => always(action, async () => {
      this.notSettled = new Error('What an import has brought can still come up in other tests');
      await this.useUp(household);
      await this.fillUp(household);
      this.notSettled = undefined;
    })).finally(() => { this.isSettledLater = false; });
    this.underWay = result;
    return await result;
  }

  /**
   * After the test, whose time limit ends the test but not what it has begun: waits until everything is settled. What
   * failed before is said by the test itself, what is not settled here too.
   */
  async end(): Promise<void> {
    await this.underWay.catch(() => undefined);
    if (this.notSettled !== undefined) {
      throw this.notSettled;
    }
  }

  private async ended(): Promise<void> {
    await until('no import is under way', async () =>
      (await this.api.get<{ content: Run[] }>('/imports/runs', { sort: 'startedAt,desc', size: 1 }))
        .content[0]?.status !== 'RUNNING');
  }

  /**
   * Nothing the household has in stock stays: an import of the time when it had used up everything closes what
   * nobody has booked on, the rest is consumed. Then none of its products is reported because of a date any more.
   */
  private async useUp({ mark }: Household): Promise<void> {
    if (mark === undefined || (await importedStock(this.api)).size === 0) {
      return;
    }
    const request = { scope: ['STOCK'], behaviour: 'UPDATE' };
    await this.carryOut(request, await this.preview(Household.of(mark, 'empty'), request));
    const left = (await this.api.getAll<{ id: number; externalRef?: string }>('/stock-entries', { open: true }))
      .filter(({ externalRef }) => externalRef !== undefined);
    for (const entry of left) {
      await this.stock.useUp(entry);
    }
    const imported = new Set(this.productsOf(Household.of(mark)).concat(this.productsOf(Household.of(mark, 'later'))));
    await until('no product of the household is reported because of a date', async () =>
      (await this.notifications()).every(({ type, product }) => type === 'BELOW_MIN'
        || !imported.has(product?.name ?? '')));
  }

  private productsOf({ stock }: Household): string[] {
    return stock.map(({ values }) => values.product);
  }

  /**
   * Too little first, and enough only once that has been reported: when the report is gone again, a comparison has seen
   * the full stock. Comparisons run one after the other and each reads the present stock, so no later one, and none
   * that was under way, can report it again.
   */
  private async fillUp({ productsWithMinimum }: Household): Promise<void> {
    const minimums = new Map(productsWithMinimum.map(({ name, minStockAmount = 0 }) => [name, minStockAmount]));
    const products = (await this.api.getAll<StoredProduct>('/products')).filter(({ name }) => minimums.has(name));
    const minimumOf = ({ name }: NamedRecord): number => minimums.get(name) ?? 0;
    const inStock = new Map(await Promise.all(products.map(async ({ id }) => [id, await this.stockOf(id)] as const)));
    const lacking = products.filter((product) => (inStock.get(product.id) ?? 0) < minimumOf(product));
    for (const product of lacking.filter(({ id }) => inStock.get(id) === 0)) {
      await this.put(product, TOO_LITTLE);
    }
    const ids = lacking.map(({ id }) => id);
    await until('the products without enough stock are reported',
      async () => (await this.belowMinimum(ids)).length === ids.length);
    for (const product of lacking) {
      await this.put(product, minimumOf(product));
    }
    await until('none of them is below its minimum any more',
      async () => (await this.belowMinimum(ids)).length === 0);
  }

  private async put(product: StoredProduct, amount: number): Promise<void> {
    const { stockUnit: unit, defaultLocation: location } = product;
    if (location === undefined) {
      throw new Error(`Nobody knows where "${product.name}" is kept`);
    }
    await this.stock.purchase(product, { amount, unit, location, dueDate: FAR_OFF });
  }

  private async stockOf(id: number): Promise<number> {
    const { stock } = await this.api.get<{ stock: { stockAmount: { amount: number } } }>(`/stock/products/${id}`);
    return stock.stockAmount.amount;
  }

  /** Which of these products are reported as below their minimum stock; there is one open report for each. */
  private async belowMinimum(ids: readonly number[]): Promise<number[]> {
    return (await this.notifications()).filter(({ type }) => type === 'BELOW_MIN')
      .map(({ product }) => product?.id ?? 0).filter((id) => ids.includes(id));
  }

  /** The open ones of all products. */
  private notifications(): Promise<{ type: string; product?: NamedRecord }[]> {
    return this.api.getAll('/notifications');
  }

  private settings(): Promise<{ key: string; value?: unknown; version?: number }[]> {
    return this.api.get('/settings');
  }
}
