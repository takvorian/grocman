import { screen, within } from '@testing-library/vue';
import { expect } from 'vitest';
import { appeared, pageBecomes, pageHas } from '@/test/events';
import { plain, type User } from '@/test/pageActions';
import { enableUploads, fileOf } from '@/test/uploads';
import { button } from './productPages';

/** Test support only: the table of W06 and its import dialog, as the tests of the CSV file and of the labels use them. */
export const rowsShown = async (): Promise<unknown> => await pageHas(() => screen.queryByRole('rowheader', { name: 'Milk' }) ?? undefined);

export function gridCell(row: string, column: string): HTMLElement {
  const index = within(screen.getByRole('grid')).getAllByRole('columnheader').findIndex((head) => head.textContent.trim() === column);
  expect(index, `column ${column}`).toBeGreaterThan(0);
  return (screen.getByRole('rowheader', { name: row }).closest('tr') as HTMLTableRowElement).cells[index] as HTMLElement;
}

export const shownIn = (row: string, column: string): string => plain(gridCell(row, column).textContent).trim();
export const question = async (): Promise<HTMLElement> => await appeared('[role="alertdialog"]') as HTMLElement;
export const dialog = async (): Promise<HTMLElement> => await appeared('[role="dialog"]') as HTMLElement;
/** What stands above the rows of the import: headline and counts. */
export const said = (): string => plain(document.getElementById('bulk-import-result')?.textContent ?? '').trim();
export const importRows = (name = 'Rows of the file'): string[] => Array.from(screen.getByRole('list', { name }).children)
  .map((row) => plain(row.textContent).replace(/\s+/g, ' ').trim());

export async function chooseFile(user: User, content: string | readonly (readonly string[])[], name = 'products.csv'): Promise<void> {
  const text = typeof content === 'string' ? content : content.map((cells) => cells.join(',')).join('\r\n');
  await user.upload(document.getElementById('bulk-import-file') as HTMLInputElement, fileOf(text, name, 'text/csv'));
}

/** Opens the import and checks a file; the preview, or what is wrong with the file, is shown afterwards. */
export async function checkFile(user: User, content: string | readonly (readonly string[])[], german = false): Promise<void> {
  await enableUploads();
  await user.click(button(german ? 'CSV importieren' : 'Import CSV'));
  await dialog();
  await chooseFile(user, content);
  await user.click(button(german ? 'Datei prüfen' : 'Check file'));
  await pageBecomes(() => expect(said()).not.toBe(''));
}
