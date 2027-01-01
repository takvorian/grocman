import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { screen, waitFor, within } from '@testing-library/vue';
import { afterEach, describe, expect, it, vi } from 'vitest';
import type { ImportCountsResponse, ImportRunResponse, ImportStageResponse } from '@/api';
import { onPage, routeIs, titleShown } from '@/test/events';
import { jsonResponse, problemResponse, withPermissions } from '@/test/fakeServer';
import { nextReading, openImports, shown, useProgressClock } from '@/test/imports/importPages';
import { counts, endAs, PREVIEW_PATH, progressTo, run, runPath, RUNS_PATH, underWay } from '@/test/imports/importServer';
import { switchLanguage } from '@/test/languageSwitch';
import { lastQuery, plain, rowsOf } from '@/test/pageActions';

const list = (): Promise<HTMLElement> => onPage(() => screen.queryByRole('table', { name: 'Import logs' }));
afterEach(() => {
  vi.useRealTimers();
});

describe('import logs under "System" (FM-IMP-5, W26.4)', () => {
  it('FM-IMP-5: the page "System" leads to all runs, the newest first, with who, whence, what and how it ended', async () => {
    const { server, router, user } = await openImports('/settings/system', { state: { runs: [
      run(3), run(9, { status: 'COMPLETED_WITH_WARNINGS', behaviour: 'SKIP', warnings: 2, startedBy: undefined })] } });
    await user.click(await onPage(() => screen.queryByRole('link', { name: 'Show import logs' })));
    await routeIs(router, ({ name }) => expect(name).toBe('settingsSystemImports'));
    await titleShown('Import logs');
    const table = await list();
    await waitFor(() => expect(rowsOf(table).map((row) => row.map(plain))).toEqual([
      ['12/09/2026, 11:00 AM', '–', 'Completed with warnings', '2', '0', 'Grocy', 'https://grocy.example.org', 'Master data', 'Leave as they are'],
      ['12/03/2026, 11:00 AM', 'Kim', 'Completed', '0', '0', 'Grocy', 'https://grocy.example.org', 'Master data', 'Update']]));
    expect(lastQuery(server, RUNS_PATH)).toMatchObject({ sort: 'startedAt,desc', page: '0' });
    expect(within(table).queryByRole('button', { name: /Delete|Actions/ })).not.toBeInTheDocument();
  });

  it('FM-IMP-5: a run has a page of its own: head, counts, messages; its start names it in breadcrumb and title', async () => {
    const { imports, router, user } = await openImports('/settings/system/imports', { state: { runs: [run(3, { warnings: 1 })] } });
    imports.messages.set(3, [{ id: 1, level: 'WARNING', code: 'PLURAL_NOT_USABLE', entity: 'UNIT', externalId: '3', recordName: 'Can' }]);
    await user.click(await onPage(() => screen.queryByRole('link', { name: /12\/0?3\/2026/ })));
    await routeIs(router, ({ name }) => expect(name).toBe('settingsSystemImportRun'));
    const title = await titleShown(/^Import of 12\/0?3\/2026/);
    await waitFor(() => expect(document.title).toContain(title.textContent.trim()));
    const facts = [...document.querySelectorAll('dl dd')].map((fact) => plain(fact.textContent));
    expect(facts).toEqual(['Completed', 'Kim', '12/03/2026, 11:01 AM', 'Grocy 4.5.0', 'https://grocy.example.org', 'Master data', 'Update']);
    expect(rowsOf(screen.getByRole('table', { name: 'Basic master data: what the import did' })))
      .toEqual([['Units', '6', '2', '0', '4', '0', '0']]);
    await waitFor(() => expect(rowsOf(screen.getByRole('table', { name: 'Messages' }))).toHaveLength(1));
    expect(screen.getByRole('link', { name: 'All import logs' })).toHaveAttribute('href', '/settings/system/imports');
  });

  it('Q-UX-2, W26.4: the text of a message stands right behind its level and wraps, also a word that is longer than the column', async () => {
    const recordName = 'Wholegrainoatflakesfromcontrolledorganiccultivation'.repeat(4);
    await openImports('/settings/system/imports/3', { state: { runs: [run(3, { warnings: 1 })], messages: new Map([[3,
      [{ id: 1, level: 'WARNING', code: 'PLURAL_NOT_USABLE', entity: 'UNIT', externalId: '3', recordName }]]]) } });
    const table = await onPage(() => screen.queryByRole('table', { name: 'Messages' }));
    await waitFor(() => expect(table).toHaveTextContent(recordName));
    expect(within(table).getAllByRole('columnheader').map((head) => plain(head.textContent).trim()))
      .toEqual(['Importance', 'Message', 'Kind of record', 'Record']);
    const row = within(table).getAllByRole('row')[1] as HTMLTableRowElement;
    for (const cell of [row.cells[1], row.cells[3]]) {
      expect(cell?.firstElementChild).toHaveClass('data-table__content--limited');
    }
    expect(row.cells[3]).toHaveTextContent(recordName);
  });

  describe('every value of the contract has a text (W26.2, W26.3, W26.4)', () => {
    type Schemas = Record<string, { properties: Record<string, { enum?: string[]; items?: { enum?: string[] } }> }>;
    const { schemas } = (JSON.parse(readFileSync(resolve(process.cwd(), '../backend/openapi/openapi.json'), 'utf8')) as
      { components: { schemas: Schemas } }).components;
    const valuesOf = <T extends string>(schema: string, property: string): T[] => {
      const found = schemas[schema]?.properties[property];
      const values = found?.enum ?? found?.items?.enum ?? [];
      expect(values.length, `${schema}.${property}`).toBeGreaterThan(1);
      return values as T[];
    };
    const scope = valuesOf<ImportRunResponse['scope'][number]>('ImportRunResponse', 'scope');
    const stageNames = valuesOf<ImportStageResponse['stage']>('ImportStageResponse', 'stage');
    const stageStatuses = valuesOf<ImportStageResponse['status']>('ImportStageResponse', 'status');
    const entities = valuesOf<ImportCountsResponse['entity']>('ImportCountsResponse', 'entity');
    const statuses = valuesOf<ImportRunResponse['status']>('ImportRunResponse', 'status');
    /** Every stage with all entities; `shift` gives the stages other statuses. */
    const stages = (shift: number): ImportStageResponse[] => stageNames.map((stage, index) => ({ stage,
      status: stageStatuses[(index + shift) % stageStatuses.length]!, counts: entities.map((entity) => counts(entity, 3, { created: 3 })) }));
    /** A value or a key instead of a text. */
    const raw = (root: HTMLElement): string[] => [...root.querySelectorAll('td, th, dd, h3, .ui-badge, label, li, p, option')]
      .map(({ textContent }) => textContent.trim())
      .filter((text) => /common\.enum|web\.import/.test(text) || [...scope, ...stageNames, ...stageStatuses, ...entities, ...statuses].includes(text as never));
    const main = () => document.querySelector('main') as HTMLElement;

    it.each(statuses.flatMap((status) => (['en', 'de'] as const).map((language) => [status, language] as const)))(
      'FM-IMP-5: in the log of a run that is %s (%s)', async (status, storedLanguage) => {
        const messages = entities.map((entity, index) => ({ id: index + 1, level: 'INFO' as const, code: 'PLURAL_NOT_USABLE', entity, recordName: 'Can' }));
        await openImports('/settings/system/imports/3', { storedLanguage,
          state: { runs: [run(3, { status, scope, stages: stages(statuses.indexOf(status)) })], messages: new Map([[3, messages]]) } });
        await onPage(() => main().querySelector<HTMLElement>('.run-stage'));
        expect(main().querySelectorAll('.run-stage')).toHaveLength(stageNames.length);
        if (status !== 'RUNNING') {
          await waitFor(() => expect(rowsOf(screen.getByRole('table', { name: /^(Messages|Meldungen)$/ }))).toHaveLength(entities.length));
        }
        expect(raw(main())).toEqual([]);
      });

    it('W26.2, W26.3: on the page of the import: each scope with its description, each stage and kind in the preview', async () => {
      const { user } = await openImports('/settings/import', { before: (server) => {
        server.on('POST', PREVIEW_PATH, () => jsonResponse({ sourceAddress: 'https://grocy.example.org', sourceVersion: '4.5.0', hints: [], questions: [],
          stages: stages(0).map(({ stage, counts: all }) => ({ stage, counts: all })) }));
      } });
      const names = { MASTER_DATA: /^Master data Units with their conversions/, STOCK: /^Stock The present stock/, PICTURES: /^Product pictures The pictures/ };
      for (const value of scope) {
        expect(screen.getByRole('checkbox', { name: names[value] })).toBeInTheDocument();
      }
      await user.click(screen.getByRole('button', { name: 'Read preview' }));
      await waitFor(() => expect(main().querySelectorAll('table')).toHaveLength(stageNames.length));
      expect(raw(main())).toEqual([]);
    });
  });

  it('FM-IMP-5: a run that goes on is followed on its page until it ends, in the language chosen', async () => {
    useProgressClock();
    const { server, imports, user } = await openImports(`/settings/system/imports/5`, { state: { runs: [underWay(5, 3)] } });
    await shown(/^An import has been running since/);
    imports.steps.push(progressTo(7));
    await nextReading();
    await waitFor(() => expect(screen.getByRole('progressbar', { name: 'Progress' })).toHaveAttribute('value', '7'));
    await switchLanguage(server, user, 'Deutsch');
    await titleShown(/^Import vom /);
    imports.steps.push(endAs('FAILED', { errors: 1 }));
    await nextReading();
    await shown(/^Der Import ist fehlgeschlagen/);
  });

  it.each([['of a run that does not exist', '9'], ['that is no number', 'abc'], ['of a number too large', '99999999999999999999']])(
    'FM-IMP-5: the address %s is "not found" and leads to the list', async (_case, id) => {
      await openImports(`/settings/system/imports/${id}`);
      await titleShown('Not found');
      expect(screen.getByRole('link', { name: /^Back/ })).toHaveAttribute('href', '/settings/system/imports');
    });

  it('FM-IMP-5: a run that could not be read can be tried again', async () => {
    const { server, user } = await openImports('/settings/system/imports/3', { state: { runs: [run(3)] },
      before: (fake) => fake.on('GET', runPath(3), () => problemResponse(503, 'UNAVAILABLE', '')) });
    const again = await onPage(() => screen.queryByRole('button', { name: 'Try again' }));
    server.on('GET', runPath(3), () => jsonResponse(run(3)));
    await user.click(again);
    await titleShown(/^Import of/);
  });

  it('Q-SEC-7: without the permission for the settings neither the import nor its logs open', async () => {
    const { server, router } = await openImports('/settings/system/imports', { before: (fake) => {
      fake.user = withPermissions('MASTERDATA_READ');
    } });
    await titleShown('No access');
    await router.push('/settings/import');
    await titleShown('No access');
    expect(server.requestsTo('GET', RUNS_PATH)).toEqual([]);
  });
});
