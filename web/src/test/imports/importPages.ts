import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { vi } from 'vitest';
import type { SettingResponse } from '@/api';
import { PROGRESS_REFRESH_MS } from '@/shared/composables/regularRefresh';
import { renderApp } from '@/test/app';
import { onPage, titleShown } from '@/test/events';
import { withPermissions, type FakeServer } from '@/test/fakeServer';
import type { holdAnswers } from '@/test/pageActions';
import { grocyHousehold, installImportServer, type ImportServer, type ImportState } from './importServer';

/** Test support only: the page of the import and the logs, opened as the administrator. */
export interface OpenOptions {
  state?: Partial<ImportState>;
  settings?: SettingResponse[];
  storedLanguage?: string;
  /** Answers held back until `open()`. */
  hold?: ReturnType<typeof holdAnswers>;
  before?: (server: FakeServer) => void;
}

export async function openImports(path = '/settings/import', options: OpenOptions = {}) {
  let imports = undefined as unknown as ImportServer;
  const user = userEvent.setup();
  const app = await renderApp(path, {
    user: withPermissions('SETTINGS_ADMIN'),
    ...(options.storedLanguage === undefined ? {} : { storedLanguage: options.storedLanguage }),
    before: (server) => {
      imports = installImportServer(server, { ...grocyHousehold(), ...options.state },
        ...(options.settings === undefined ? [] : [options.settings] as const));
      options.before?.(server);
      options.hold?.before(server);
    },
  });
  if (path === '/settings/import') {
    await titleShown(/^Import (from|aus) Grocy$/);
  }
  return { ...app, imports, user };
}

/** Call it before the page opens: the page reads the progress of a run at an interval, which the test moves on. */
export function useProgressClock(): void {
  vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'], shouldAdvanceTime: true });
}
export const nextReading = async (): Promise<void> => {
  await vi.advanceTimersByTimeAsync(PROGRESS_REFRESH_MS);
};

export const step = (title: string | RegExp): HTMLElement => screen.getByRole('region', { name: title });
export const button = (name: string): HTMLElement => screen.getByRole('button', { name });
export const shown = (text: string | RegExp): Promise<HTMLElement> => onPage(() => screen.queryByText(text));
/** Whether the user may go on: the steps with how they stand. */
export const overview = (): string[] => within(screen.getByRole('list', { name: 'Steps of the import' })).getAllByRole('listitem')
  .map((item) => `${[...item.children].map((part) => part.textContent.trim()).join(' ')}${item.getAttribute('aria-current') === 'step' ? ' *' : ''}`);

type User = Awaited<ReturnType<typeof openImports>>['user'];
export async function readPreview(user: User, name = 'Read preview'): Promise<void> {
  await user.click(await onPage(() => screen.queryByRole('button', { name })));
  await onPage(() => screen.queryByRole('button', { name: 'Read preview again' }));
  await shown(/^Read from/);
}
export const record = (name: string): HTMLElement => screen.getByRole('group', { name });
export const abbreviation = (name: string): HTMLElement =>
  within(record(name)).getByRole('textbox', { name: /What is the abbreviation/ });
/** The only answer the household of the test server still needs. */
export const answerGlass = (user: User): Promise<void> => user.type(abbreviation('Glass'), 'gl');
export async function startImport(user: User): Promise<void> {
  await user.click(button('Start import'));
  const question = await onPage(() => screen.queryByRole('alertdialog', { name: 'Start the import?' }));
  await user.click(within(question).getByRole('button', { name: 'Start import' }));
}
