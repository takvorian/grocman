import { screen } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { FEATURES } from '@/app/features/registry';
import { renderApp, settle, type AppOptions } from '@/test/app';
import { onPage, pageBecomes } from '@/test/events';
import { demoFeature } from '@/test/demo/demoFeature';
import { DEMO_PATH, demoItem, installDemoServer, type DemoItem } from '@/test/demo/demoServer';
import { jsonResponse, testUser, type FakeServer } from '@/test/fakeServer';
import { expectBusyWithFocus, expectReady } from '@/test/pageActions';

/** A data set that breaks every naive CSV writer. */
function trickyItems(): DemoItem[] {
  return [
    demoItem(1, { name: 'Milk; "fresh"', category: 'Dairy, cooled', quantity: 1234.5, price: 0.1234,
      bestBefore: '2026-12-18', updatedAt: '2026-12-18T23:30:00Z', active: true }),
    demoItem(2, { name: '=SUM(A1)', category: '@team', quantity: -2.25, price: 3, bestBefore: undefined,
      updatedAt: '2026-07-01T09:05:00Z', active: false }),
    demoItem(3, { name: 'Käse\nmit Zeilenumbruch', category: 'Größe', quantity: 0.0001, price: 10,
      bestBefore: '2027-01-02', updatedAt: '2026-01-31T12:00:00Z', active: true }),
  ];
}

interface Download {
  name: string;
  bytes: Uint8Array;
}

let downloads: Download[] = [];
let blobs: Map<string, Blob>;

beforeEach(() => {
  downloads = [];
  blobs = new Map();
  let next = 0;
  Object.assign(URL, {
    createObjectURL: (blob: Blob) => {
      next += 1;
      blobs.set(`blob:test/${next}`, blob);
      return `blob:test/${next}`;
    },
    revokeObjectURL: () => undefined,
  });
  vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function click(this: HTMLAnchorElement) {
    const blob = blobs.get(this.href);
    if (blob !== undefined) {
      void blob.arrayBuffer().then((buffer) => downloads.push({ name: this.download, bytes: new Uint8Array(buffer) }));
    }
  });
  vi.useFakeTimers({ toFake: ['Date'] });
  vi.setSystemTime(new Date('2026-12-20T10:00:00Z'));
});

afterEach(() => {
  vi.useRealTimers();
});

async function renderDemo(items: DemoItem[], options: AppOptions = {}) {
  const app = await renderApp('/demo', {
    user: testUser(), features: [...FEATURES, demoFeature], ...options,
    before: (server) => {
      installDemoServer(server, items);
      server.views.set('demo.items', { version: 0, content: { columns: { updatedAt: true } } });
      options.before?.(server);
    },
  });
  await onPage(() => screen.queryByRole('table'));
  await pageBecomes(() => expect(screen.getAllByRole('rowheader').length).toBeGreaterThan(0));
  return { ...app, user: userEvent.setup() };
}

async function exported(): Promise<Download> {
  await vi.waitFor(() => expect(downloads).toHaveLength(1));
  return downloads[0] as Download;
}

const BOM = [0xef, 0xbb, 0xbf];

describe('CSV export (W00.6)', () => {
  it('W00.6: English: comma separated, decimal point, ISO dates, quoted and neutralised cells, byte for byte',
    async () => {
      const { user, server } = await renderDemo(trickyItems());
      await user.click(screen.getByRole('button', { name: 'Export CSV' }));
      const file = await exported();
      expect(file.name).toBe('Demo items-2026-12-20.csv');
      expect([...file.bytes.slice(0, 3)]).toEqual(BOM);
      expect(new TextDecoder('utf-8', { ignoreBOM: true }).decode(file.bytes)).toBe('\ufeff'
        + 'Name,Category,Quantity,Price,Best before,Changed,Active\r\n'
        + '\'=SUM(A1),\'@team,-2.25,3,,2026-07-01 11:05,No\r\n'
        + '"Käse\nmit Zeilenumbruch",Größe,0.0001,10,2027-01-02,2026-01-31 13:00,Yes\r\n'
        + '"Milk; ""fresh""","Dairy, cooled",1234.5,0.1234,2026-12-18,2026-12-19 00:30,Yes\r\n');
      const exportRequest = server.requestsTo('GET', DEMO_PATH).at(-1) as Request;
      expect(Object.fromEntries(new URL(exportRequest.url).searchParams))
        .toEqual({ page: '0', size: '500', sort: 'name,asc' });
    });

  it('W00.6: German: semicolon separated, decimal comma, the same ISO dates; the current filter and sort apply',
    async () => {
      const { user } = await renderDemo(trickyItems(), { user: testUser({ language: 'de' }) });
      await user.click(screen.getByRole('button', { name: 'Preis' }));
      await vi.waitFor(() => expect(screen.getAllByRole('rowheader')[0]).toHaveTextContent('Milk'));
      await user.selectOptions(screen.getByRole('combobox', { name: 'Aktiv' }), 'true');
      await vi.waitFor(() => expect(screen.getAllByRole('rowheader')).toHaveLength(2));
      await user.click(screen.getByRole('button', { name: 'CSV exportieren' }));
      const file = await exported();
      expect(file.name).toBe('Demo-Einträge-2026-12-20.csv');
      expect(new TextDecoder('utf-8', { ignoreBOM: true }).decode(file.bytes)).toBe('\ufeff'
        + 'Name;Kategorie;Menge;Preis;Mindestens haltbar bis;Geändert;Aktiv\r\n'
        + '"Milk; ""fresh""";Dairy, cooled;1234,5;0,1234;2026-12-18;2026-12-19 00:30;Ja\r\n'
        + '"Käse\nmit Zeilenumbruch";Größe;0,0001;10;2027-01-02;2026-01-31 13:00;Ja\r\n');
    });

  it('W00.6: all pages are fetched one after the other; the visible columns in their order', async () => {
    const items = Array.from({ length: 1203 }, (_, index) => demoItem(index + 1, { name: `N${index + 1}` }));
    const { user, server } = await renderDemo(items, {
      before: (fake) => fake.views.set('demo.items', { version: 0, content: { columns: { category: false,
        price: false, bestBefore: false, active: false } } }),
    });
    await user.click(screen.getByRole('button', { name: 'Export CSV' }));
    const file = await exported();
    const lines = new TextDecoder().decode(file.bytes).split('\r\n');
    expect(lines[0]).toBe('Name,Quantity');
    expect(lines).toHaveLength(1203 + 2); // header, rows, the empty string after the last CRLF
    const pages = server.requestsTo('GET', DEMO_PATH).slice(-3).map((request) => new URL(request.url).searchParams
      .get('page'));
    expect(pages).toEqual(['0', '1', '2']);
  });

  it('W00.6: more than the limit is refused with a clear message instead of an endless download', async () => {
    const { user } = await renderDemo(trickyItems(), {
      before: (fake) => fake.on('GET', DEMO_PATH, (request) => {
        const size = Number(new URL(request.url).searchParams.get('size'));
        return jsonResponse({ content: trickyItems().slice(0, Math.min(size, 3)), page: 0, size,
          totalElements: 12345 });
      }),
    });
    await user.click(screen.getByRole('button', { name: 'Export CSV' }));
    expect(await screen.findByText('The list has 12,345 entries, but at most 10,000 can be exported at once. '
      + 'Please narrow the search or the filters.')).toBeInTheDocument();
    expect(downloads).toEqual([]);
    await user.click(screen.getByRole('button', { name: 'Close message' }));
    expect(screen.queryByText(/at most 10,000/)).toBeNull();
  });

  it('W00.6: a running export shows its progress and can be cancelled', async () => {
    let release: (() => void) | undefined;
    const { user, server } = await renderDemo(trickyItems());
    server.on('GET', DEMO_PATH, async (request) => {
      const page = Number(new URL(request.url).searchParams.get('page'));
      if (page === 1) {
        await new Promise<void>((resolve) => {
          release = resolve;
        });
      }
      return jsonResponse({ content: page === 0 ? Array.from({ length: 500 }, (_, index) => demoItem(index + 1)) : [],
        page, size: 500, totalElements: 900 });
    });
    await user.click(screen.getByRole('button', { name: 'Export CSV' }));
    expect(await screen.findByText('Exporting: 500 of 900 entries')).toBeInTheDocument();
    expect(screen.getByRole('progressbar', { name: 'Export CSV' })).toHaveAttribute('value', '500');
    expectBusyWithFocus(screen.getByRole('button', { name: 'Export CSV' }));
    await user.click(screen.getByRole('button', { name: 'Cancel export' }));
    await vi.waitFor(() => expect(screen.queryByText(/Exporting/)).toBeNull());
    expectReady(screen.getByRole('button', { name: 'Export CSV' }));
    release?.();
    expect(downloads).toEqual([]);
    expect(server.requestsTo('GET', DEMO_PATH).at(-1)?.signal.aborted).toBe(true);
  });

  it('W00.6: the export keeps the filter it started with, even when the user changes the list meanwhile', async () => {
    let release: (() => void) | undefined;
    const items = Array.from({ length: 700 }, (_, index) => demoItem(index + 1, { category: 'Fruit' }));
    const { user, server } = await renderDemo(items);
    const original = server.handlerFor('GET', DEMO_PATH);
    server.on('GET', DEMO_PATH, async (request) => {
      const params = new URL(request.url).searchParams;
      if (params.get('size') === '500' && params.get('page') === '0') {
        await new Promise<void>((resolve) => {
          release = resolve;
        });
      }
      return original(request);
    });
    await user.click(screen.getByRole('button', { name: 'Export CSV' }));
    await vi.waitFor(() => expect(release).toBeDefined());
    await user.selectOptions(screen.getByRole('combobox', { name: 'Category' }), 'Fruit');
    release?.();
    await exported();
    const exportPages = server.requestsTo('GET', DEMO_PATH).map((request) => new URL(request.url).searchParams)
      .filter((params) => params.get('size') === '500');
    expect(exportPages.map((params) => [params.get('page'), params.get('category')])).toEqual([['0', null], ['1', null]]);
  });

  /** Answers the export's pages from two fixed lists (what the server had at each request). */
  function exportPages(server: FakeServer, pages: { content: DemoItem[]; total: number }[]): void {
    const original = server.handlerFor('GET', DEMO_PATH);
    server.on('GET', DEMO_PATH, (request) => {
      const params = new URL(request.url).searchParams;
      const page = pages[Number(params.get('page'))];
      return params.get('size') === '500' && page !== undefined
        ? jsonResponse({ content: page.content, page: Number(params.get('page')), size: 500, totalElements: page.total })
        : original(request);
    });
  }

  const range = (from: number, to: number): DemoItem[] => Array.from({ length: to - from + 1 },
    (_, index) => demoItem(from + index, { name: `N${from + index}` }));

  it('W00.6: a row that moved to the next page while exporting is written once', async () => {
    const { user, server } = await renderDemo(trickyItems());
    exportPages(server, [{ content: range(1, 500), total: 900 }, { content: range(500, 900), total: 900 }]);
    await user.click(screen.getByRole('button', { name: 'Export CSV' }));
    const lines = new TextDecoder().decode((await exported()).bytes).split('\r\n');
    expect(lines).toHaveLength(900 + 2);
    expect(lines.filter((line) => line.startsWith('N500,'))).toHaveLength(1);
    expect(screen.queryByText(/during the export/)).toBeNull();
  });

  it('W00.6: rows missing because the list changed during the export are reported; the file is still offered',
    async () => {
      const { user, server } = await renderDemo(trickyItems());
      exportPages(server, [{ content: range(1, 500), total: 900 }, { content: range(502, 900), total: 900 }]);
      await user.click(screen.getByRole('button', { name: 'Export CSV' }));
      await exported();
      expect(await screen.findByText('The file contains 899 entries, but the list now has 900: entries were added, '
        + 'changed or deleted during the export. Export again for a complete file.')).toBeInTheDocument();
    });

  it('W00.6: a total that changed between the pages is reported even when the count fits', async () => {
    const { user, server } = await renderDemo(trickyItems());
    exportPages(server, [{ content: range(1, 500), total: 900 }, { content: range(502, 900), total: 899 }]);
    await user.click(screen.getByRole('button', { name: 'Export CSV' }));
    await exported();
    expect(await screen.findByText(/The file contains 899 entries, but the list now has 899/)).toBeInTheDocument();
  });

  it('W00.6: a failure in the middle of the export says so and offers no file', async () => {
    const { user, server } = await renderDemo(trickyItems());
    const original = server.handlerFor('GET', DEMO_PATH);
    server.on('GET', DEMO_PATH, (request) => {
      const params = new URL(request.url).searchParams;
      if (params.get('size') === '500' && params.get('page') === '1') {
        return Promise.reject(new TypeError('offline'));
      }
      return params.get('size') === '500'
        ? jsonResponse({ content: range(1, 500), page: 0, size: 500, totalElements: 900 }) : original(request);
    });
    await user.click(screen.getByRole('button', { name: 'Export CSV' }));
    expect(await screen.findByText('The export failed. Please try again.')).toBeInTheDocument();
    await new Promise((resolve) => setTimeout(resolve, 20));
    expect(downloads).toEqual([]);
  });

  it('M1-W0b (N3) W00.6, Q-UX-1: after an export the focus is on its button again', async () => {
    const { user } = await renderDemo(trickyItems());
    const button = screen.getByRole('button', { name: 'Export CSV' });
    await user.click(button);
    await vi.waitFor(() => expectReady(button));
    await settle();
    expect(button).toHaveFocus();
  });
});
