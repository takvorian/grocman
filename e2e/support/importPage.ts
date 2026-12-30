import { expect, type Locator } from '@playwright/test';
import type { App } from './app';
import { withProductGroupsAlone } from './exclusive';
import { numberIn } from './formats';
import type { Behaviour, Counts, GrocyImports, Household, Preview, Run, Stage } from './grocy';
import { beginningWith } from './patterns';

const PREVIEW = '/api/v1/imports/grocy/preview';
const START = '/api/v1/imports/grocy/run';
/** What the page asks while an import runs. */
const PROGRESS = '**/api/v1/imports/runs/*';
/** Reads all of Grocy; the first import creates everything. */
const IMPORT_TIMEOUT = 60_000;
/** In the order of the columns. */
const COUNTERS = ['read', 'created', 'updated', 'unchanged', 'skipped', 'failed'] as const;

/** What a stage did, or would do: one row for each kind of record. */
async function expectCounts(app: App, caption: string, { stage, counts }: Stage): Promise<void> {
  const table = app.region(`web.import.count.${caption}`, [app.t(`common.enum.ImportStageKey.${stage}`)]);
  const kinds = counts.map(({ entity }) => app.t(`common.enum.ImportEntity.${entity}`));
  await expect(table.getByRole('rowheader')).toHaveText(kinds);
  for (const kind of counts) {
    const numbers = COUNTERS.map((counter) => numberIn('en', kind[counter]));
    await expect(app.row(app.t(`common.enum.ImportEntity.${kind.entity}`), table).getByRole('cell'))
      .toHaveText(numbers);
  }
}

/** The report of a run (W26.4), on the page of the import and in the log. */
export async function expectReport(app: App, run: Run): Promise<void> {
  const ended = run.status === 'COMPLETED' ? 'completed' : 'completedWithWarnings';
  await expect(app.page.getByRole('status').filter({ hasText: app.t(`web.import.result.${ended}`) }))
    .toContainText(app.t('web.import.result.numbers', [run.warnings, run.errors]));
  for (const stage of run.stages) {
    await expectCounts(app, 'caption', stage);
  }
}

/** The page of the import (W26), in English. */
export class ImportPage {
  constructor(private readonly app: App, private readonly imports: GrocyImports) {}

  /** Settings → Import (W23.1). */
  static async open(app: App, imports: GrocyImports): Promise<ImportPage> {
    await app.page.goto('/');
    await app.navigationLink('web.nav.settings').click();
    await app.page.getByRole('link', { name: app.t('web.settings.tab.import'), exact: true }).click();
    await expect(app.heading(app.t('web.import.title'))).toBeVisible();
    return new ImportPage(app, imports);
  }

  /** W26.1: address and key; a key that is stored already is replaced. */
  async connect(address: string, key: string): Promise<void> {
    const { app } = this;
    const label = app.t('web.settings.import.grocyApiKey.label');
    const secret = app.page.getByRole('group', { name: label, exact: true });
    await app.field('web.settings.import.grocyAddress.label').fill(address);
    await app.button('web.settings.secret.enter', secret).or(app.button('web.settings.secret.change', secret)).click();
    await secret.getByLabel(app.t('web.settings.secret.newValue', [label]), { exact: true }).fill(key);
    await app.button('web.settings.save').click();
    await expect(app.button('web.settings.secret.change', secret)).toBeVisible();
  }

  /** What the check of the connection says, with the facts it names. */
  async expectConnection(status: 'ok' | 'accessRefused', facts: Record<string, string>): Promise<void> {
    const connection = this.step(1, 'connection');
    await this.app.button('web.import.connection.check', connection).click();
    await expect(connection.getByText(this.app.t(`web.import.connection.status.${status}`), { exact: true }))
      .toBeVisible();
    await expect(connection.getByRole('term'))
      .toHaveText(Object.keys(facts).map((fact) => this.app.t(`web.import.connection.${fact}`)));
    await expect(connection.getByRole('definition')).toHaveText(Object.values(facts));
  }

  /** W26.2: what happens to records that were imported before. */
  async choose(behaviour: Behaviour): Promise<void> {
    await this.app.page.getByRole('radiogroup', { name: this.app.t('web.import.behaviour.label') })
      .getByRole('radio', { name: this.app.t(`common.enum.ImportBehaviour.${behaviour}`), exact: true }).check();
  }

  /** The preview is refused, and says why. */
  async expectPreviewRefused(key: string): Promise<void> {
    await this.previewButton.click();
    await expect(this.step(2, 'preview').getByText(this.app.t(key), { exact: true })).toBeVisible();
  }

  /** W26.3: reads the preview, compares its numbers with the answer of the server, and gives this answer. */
  async readPreview(): Promise<Preview> {
    const { app } = this;
    const answer = app.page.waitForResponse((response) => response.url().endsWith(PREVIEW),
      { timeout: IMPORT_TIMEOUT });
    await this.previewButton.click();
    const preview = await (await answer).json() as Preview;
    await expect(this.step(2, 'preview').getByText(
      app.t('web.import.preview.source', [preview.sourceAddress, preview.sourceVersion]), { exact: true }))
      .toBeVisible();
    for (const stage of preview.stages) {
      await expectCounts(app, 'plannedCaption', stage);
    }
    return preview;
  }

  /** The hints of the preview about one kind of record stand together, and nothing is missing (W26.3). */
  async expectHints(level: 'INFO' | 'WARNING', entity: string, { hints }: Preview): Promise<void> {
    const { t } = this.app;
    const expected = hints.filter((hint) => hint.level === level && hint.entity === entity);
    const group = this.step(2, 'preview').getByRole('group').filter({ hasText: beginningWith(
      t('web.import.hints.group', [t(`common.enum.ImportMessageLevel.${level}`),
        t(`common.enum.ImportEntity.${entity}`), expected.length])) });
    for (const { text } of expected) {
      await expect(group.getByRole('listitem', { includeHidden: true }).filter({ hasText: text })).toHaveCount(1);
    }
  }

  /** The field of a question about a record (W26.3). */
  question(record: string, code: string): Locator {
    return this.app.field(`server.import.question.${code}`,
      this.step(2, 'preview').getByRole('group', { name: record, exact: true }));
  }

  /**
   * W26.4: starts the import, sees it under way and waits for its report. The page asks every two seconds how far it
   * is; its first question is held back until the page has said that an import runs, however fast it is.
   */
  async start(): Promise<Run> {
    return await withProductGroupsAlone(async () => {
      const { app } = this;
      const { page } = app;
      let release = (): void => undefined;
      const seen = new Promise<void>((resolve) => { release = resolve; });
      await page.route(PROGRESS, async (route) => {
        await seen;
        await route.fallback();
      });
      const answer = page.waitForResponse((response) => response.url().endsWith(START));
      const step = this.step(3, 'import');
      await app.button('web.import.start.button', step).click();
      await app.button('web.import.start.button', page.getByRole('alertdialog',
        { name: app.t('web.import.start.title'), exact: true })).click();
      const { id } = await (await answer).json() as Run;
      try {
        await expect(step.getByText(app.t('web.import.progress.goesOn'))).toBeVisible();
      } finally {
        release();
      }
      await expect(this.log.getByRole('link', { name: app.t('web.import.log.own'), exact: true }))
        .toBeVisible({ timeout: IMPORT_TIMEOUT });
      await page.unroute(PROGRESS);
      const run = await this.imports.run(id);
      await expectReport(app, run);
      return run;
    });
  }

  private get log(): Locator {
    return this.step(4, 'log');
  }

  private get previewButton(): Locator {
    const step = this.step(2, 'preview');
    return this.app.button('web.import.preview.read', step).or(this.app.button('web.import.preview.readAgain', step));
  }

  private step(number: number, name: 'connection' | 'preview' | 'import' | 'log'): Locator {
    return this.app.region('web.import.step.title', [String(number), this.app.t(`web.import.step.${name}`)]);
  }
}

/** Everything read was either created, changed, left alone or left out, and nothing failed (FM-IMP-3). */
export function expectAccounted(stages: readonly Stage[], sizes: Record<string, number>): void {
  const kinds = stages.flatMap(({ counts }) => counts);
  expect(Object.fromEntries(kinds.map(({ entity, read }) => [entity, read]))).toEqual(sizes);
  const sumOf = ({ created, updated, unchanged, skipped }: Counts): number => created + updated + unchanged + skipped;
  expect(kinds.map(sumOf)).toEqual(kinds.map(({ read }) => read));
}

/** Everything is as Grocy has it already; left out are only the conversions nobody has confirmed (FM-IMP-3). */
export function expectNothingToDo(stages: readonly Stage[], household: Household): void {
  const { sizes, unconfirmed } = household;
  expect(stages.flatMap(({ counts }) => counts)).toEqual(Object.entries(sizes).map(([entity, read]) => {
    const skipped = entity === 'PRODUCT_CONVERSION' ? unconfirmed : 0;
    return { entity, read, created: 0, updated: 0, unchanged: read - skipped, skipped, failed: 0 };
  }));
}
