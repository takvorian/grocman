import { expect, type Locator } from '@playwright/test';
import type { App } from './app';
import { IMPORT_MILLISECONDS } from './exclusive';
import { numberIn } from './formats';
import type { GrocyImports, Preview, Run } from './grocy';
import type { Behaviour, Counts, Household, ImportScope, Situation, Stage } from './household';
import { beginningWith } from './patterns';

const PREVIEW = '/api/v1/imports/grocy/preview';
const START = '/api/v1/imports/grocy/run';
/** What the page asks while an import runs. */
const PROGRESS = '**/api/v1/imports/runs/*';
const SCOPES: readonly ImportScope[] = ['MASTER_DATA', 'STOCK', 'PICTURES'];
/** In the order of the columns. */
const COUNTERS = ['read', 'created', 'updated', 'unchanged', 'skipped', 'failed'] as const;

/** What the page says a stage did, or would do: one row for each kind of record. */
async function expectCounts(app: App, caption: string, { stage, counts: answered }: Stage,
  expected: readonly Counts[]): Promise<void> {
  const counts = expected.filter(({ entity }) => answered.some((kind) => kind.entity === entity));
  const table = app.region(`web.import.count.${caption}`, [app.t(`common.enum.ImportStageKey.${stage}`)]);
  const kinds = counts.map(({ entity }) => app.t(`common.enum.ImportEntity.${entity}`));
  await expect(table.getByRole('rowheader')).toHaveText(kinds);
  for (const kind of counts) {
    const numbers = COUNTERS.map((counter) => numberIn('en', kind[counter]));
    await expect(app.row(app.t(`common.enum.ImportEntity.${kind.entity}`), table).getByRole('cell'))
      .toHaveText(numbers);
  }
}

/** The report of a run (W26.4), on the page of the import and in the log, with exactly these counts. */
export async function expectReport(app: App, run: Run, counts: readonly Counts[]): Promise<void> {
  const ended = run.status === 'COMPLETED' ? 'completed' : 'completedWithWarnings';
  await expect(app.page.getByRole('status').filter({ hasText: app.t(`web.import.result.${ended}`) }))
    .toContainText(app.t('web.import.result.numbers', [run.warnings, run.errors]));
  for (const stage of run.stages) {
    await expectCounts(app, 'caption', stage, counts);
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
    // The button is back after a refusal, too.
    await expect.poll(() => this.imports.address(), { message: 'the address is saved' }).toBe(address);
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

  /** W26.2: what is imported, and what happens to records that were imported before. */
  async choose(behaviour: Behaviour, scopes: readonly ImportScope[] = ['MASTER_DATA']): Promise<void> {
    const group = this.app.page.getByRole('group', { name: this.app.t('web.import.scope.label'), exact: true });
    for (const scope of SCOPES) {
      // What belongs to it stands behind it in the same label.
      await group.getByRole('checkbox', { name: beginningWith(this.app.t(`common.enum.ImportScope.${scope}`)) })
        .setChecked(scopes.includes(scope));
    }
    await this.app.page.getByRole('radiogroup', { name: this.app.t('web.import.behaviour.label') })
      .getByRole('radio', { name: this.app.t(`common.enum.ImportBehaviour.${behaviour}`), exact: true }).check();
  }

  /** The preview is refused, and says why. */
  async expectPreviewRefused(key: string): Promise<void> {
    await this.previewButton.click();
    await expect(this.step(2, 'preview').getByText(this.app.t(key), { exact: true })).toBeVisible();
  }

  /**
   * W26.3: reads the preview. Its counts and hints are those that follow from the household and what GrocMan has, and
   * the page shows them; so does the answer of the server, which is returned.
   */
  async readPreview(household: Household, situation: Situation): Promise<Preview> {
    const { app } = this;
    const answer = app.page.waitForResponse((response) => response.url().endsWith(PREVIEW),
      { timeout: IMPORT_MILLISECONDS });
    await this.previewButton.click();
    const preview = await (await answer).json() as Preview;
    expect(preview.sourceAddress).toBe(household.address);
    await expect(this.step(2, 'preview').getByText(
      app.t('web.import.preview.source', [preview.sourceAddress, preview.sourceVersion]), { exact: true }))
      .toBeVisible();
    household.expectPreview(preview, situation, app.t);
    const counts = household.counts(situation, 'preview');
    for (const stage of preview.stages) {
      await expectCounts(app, 'plannedCaption', stage, counts);
    }
    await this.expectHints(preview);
    return preview;
  }

  /**
   * Every hint of the answer is on the page: one about records of a kind in the group of its level and kind, with the
   * record it is about, one about the whole import by itself.
   */
  private async expectHints({ hints }: Preview): Promise<void> {
    const { t } = this.app;
    const preview = this.step(2, 'preview');
    for (const { level, entity, recordName = '', text } of hints) {
      if (entity === undefined) {
        await expect(preview.getByText(text, { exact: true })).toHaveCount(1);
        continue;
      }
      const together = hints.filter((hint) => hint.level === level && hint.entity === entity);
      const group = preview.getByRole('group').filter({ hasText: beginningWith(t('web.import.hints.group',
        [t(`common.enum.ImportMessageLevel.${level}`), t(`common.enum.ImportEntity.${entity}`), together.length])) });
      await expect(group.getByRole('listitem', { includeHidden: true }).filter({ hasText: text })
        .filter({ hasText: recordName })).toHaveCount(1);
    }
  }

  /** The field of a question about a record (W26.3). */
  question(record: string, code: string): Locator {
    return this.app.field(`server.import.question.${code}`,
      this.step(2, 'preview').getByRole('group', { name: record, exact: true }));
  }

  /**
   * W26.4: starts the import, sees it under way and waits for its report. The page asks every two seconds how far it
   * is; its first question is held back until the page has said that an import runs, however fast it is. What
   * it has done and said follows from the household and what GrocMan had before, and the page shows it.
   */
  async start(household: Household, situation: Situation): Promise<Run> {
    return await this.imports.alone(household, async () => {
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
        .toBeVisible({ timeout: IMPORT_MILLISECONDS });
      await page.unroute(PROGRESS);
      const run = await this.imports.run(id);
      expect(run).toMatchObject({ errors: 0, sourceAddress: household.address });
      household.expectRun(run, await this.imports.messages(id), situation, app.t);
      await expectReport(app, run, household.counts(situation, 'run'));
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
