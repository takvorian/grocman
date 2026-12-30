import { screen, waitFor, within } from '@testing-library/vue';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { onPage, routeIs, titleShown } from '@/test/events';
import { jsonResponse, problemResponse, withPermissions } from '@/test/fakeServer';
import { nextReading, openImports, shown, useProgressClock } from '@/test/imports/importPages';
import { endAs, progressTo, run, runPath, RUNS_PATH, underWay } from '@/test/imports/importServer';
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
