import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { onTestFinished, vi, type Mock } from 'vitest';
import type { Permission } from '@/api';
import { renderApp, type AppOptions } from '@/test/app';
import { onPage } from '@/test/events';
import { withPermissions, type FakeServer } from '@/test/fakeServer';
import { plain, rowsOf, type User } from '@/test/pageActions';
import { household, installLabelsServer, type LabelsState } from './labelsServer';

/** Test support only: the pages of the labels in the whole application against the test server. */
export const READER: Permission[] = ['MASTERDATA_READ'];
export const WRITER: Permission[] = ['MASTERDATA_READ', 'MASTERDATA_WRITE'];

export interface LabelPageOptions extends AppOptions {
  permissions?: Permission[];
  german?: boolean;
  /** Labels on the print list, by the id of the product. */
  listed?: Partial<Record<number, number>>;
  defaultFormat?: number;
  /** Changes the records before the page reads them. */
  arrange?: (state: LabelsState, server: FakeServer) => void;
}

export async function renderLabels(path: string, options: LabelPageOptions = {}) {
  const state = household(options.listed);
  const user = withPermissions(...(options.permissions ?? WRITER));
  let settings: ReturnType<typeof installLabelsServer> | undefined;
  const app = await renderApp(path, {
    ...options, ...(options.german === true ? { storedLanguage: 'de' } : {}),
    user: options.german === true ? { ...user, language: 'de' } : user,
    before: (server) => {
      settings = installLabelsServer(server, state, options.defaultFormat);
      options.arrange?.(state, server);
      options.before?.(server);
    },
  });
  return { ...app, state, settings: settings as ReturnType<typeof installLabelsServer>,
    user: userEvent.setup({ delay: null }) };
}

/** The print page with its list and the first preview. */
export async function renderPrint(options: LabelPageOptions = {}) {
  const app = await renderLabels('/labels', options);
  const german = options.german === true;
  await onPage(() => screen.queryByRole('table', { name: german ? 'Druckliste' : 'Print list' }));
  await onPage(() => screen.queryByRole('group', { name: german ? 'Erstes freies Etikett wählen' : 'Choose the first free label' }));
  return app;
}

export const listRows = (): string[][] => rowsOf(screen.getByRole('table', { name: 'Print list' }));
export const copiesOf = (name: string) => screen.getByRole<HTMLInputElement>('textbox',
  { name: `Number of labels for ${name}` });
export const searchField = () => screen.getByRole('searchbox', { name: 'Search product · barcode or QR code' });
export const button = (name: string) => screen.getByRole('button', { name });

/** What the places of the first sheet are called, from the first one. */
export const placeNames = (): string[] => within(screen.getByRole('group', { name: 'Choose the first free label' }))
  .getAllByRole('button').map((place) => place.getAttribute('aria-label') ?? '');
export const statuses = (): string[] => screen.getAllByRole('status').map(({ textContent }) => plain(textContent));

const SCANNER_GAP_MS = 5;
const PERSON_GAP_MS = 200;
/** How long no key came before a scan. */
const PAUSE_MS = 1000;
const PAUSE_BETWEEN_SCANS_MS = 300;
/** Later than any key a test presses otherwise. */
let keyTime = 1e13;

/** A hand scanner and a person differ in the time their keys carry, not in the time the test takes. */
async function withKeysEvery(gap: number, press: () => Promise<void>, pause = PAUSE_MS): Promise<void> {
  keyTime += pause;
  const time = vi.spyOn(Event.prototype, 'timeStamp', 'get').mockImplementation(() => (keyTime += gap));
  try {
    await press();
  } finally {
    time.mockRestore();
  }
}

/** Types a name or a code and searches. */
export async function search(user: User, text: string): Promise<void> {
  await user.clear(searchField());
  await withKeysEvery(PERSON_GAP_MS, () => user.type(searchField(), `${text}{Enter}`));
}

/** Keys as a hand scanner sends them: much faster than anyone types. Several codes follow each other quickly. */
export async function scan(user: User, first: string, ...next: string[]): Promise<void> {
  await withKeysEvery(SCANNER_GAP_MS, () => user.keyboard(`${first}{Enter}`));
  for (const code of next) {
    await withKeysEvery(SCANNER_GAP_MS, () => user.keyboard(`${code}{Enter}`), PAUSE_BETWEEN_SCANS_MS);
  }
}

export interface OpenedTab {
  open: Mock;
  tab: { closed: boolean; document: { title: string }; location: { replace: Mock }; close: Mock };
}

/** The new tab of the browser; `blocked`: a pop-up blocker refuses it. */
export function fakeTab(blocked = false): OpenedTab {
  const tab = { closed: false, document: { title: '' }, location: { replace: vi.fn() }, close: vi.fn() };
  const open = vi.fn(() => (blocked ? null : tab));
  vi.stubGlobal('open', open);
  const { createObjectURL } = URL;
  URL.createObjectURL = vi.fn(() => 'blob:labels');
  onTestFinished(() => {
    vi.unstubAllGlobals();
    URL.createObjectURL = createObjectURL;
  });
  return { open, tab };
}
