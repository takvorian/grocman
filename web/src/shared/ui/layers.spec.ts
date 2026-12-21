import { readdirSync, readFileSync } from 'node:fs';
import { join, relative, resolve } from 'node:path';
import { render, screen } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { defineComponent, h } from 'vue';
import { installUiKit } from './install';
import { LAYER, PAGE_LAYER_LIMIT } from './layers';
import type { MenuEntry } from './menu';
import UiDialog from './UiDialog.vue';
import UiMenuButton from './UiMenuButton.vue';

const SOURCES = resolve(import.meta.dirname, '../..');
const NUMBERED_LAYER = /(?:z-index\s*:|zIndex\s*[:=])\s*['"]?(\d+)/g;

function sourceFiles(directory: string): string[] {
  return readdirSync(directory, { withFileTypes: true }).flatMap((entry) => {
    const path = join(directory, entry.name);
    if (entry.isDirectory()) {
      return sourceFiles(path);
    }
    return /\.(vue|ts|css)$/.test(entry.name) && !entry.name.endsWith('.spec.ts') ? [path] : [];
  });
}

/** The z-index of the element or of its nearest ancestor with an inline one (the layer it lies in). */
function zIndexOf(element: Element): number {
  for (let current: Element | null = element; current !== null; current = current.parentElement) {
    const value = (current as HTMLElement).style.zIndex;
    if (value !== '') {
      return Number(value);
    }
  }
  return 0;
}

describe('layers above the page (W00, H6)', () => {
  it('W00: drawer < dialog < notices < popups', () => {
    expect(LAYER.drawer).toBeLessThan(LAYER.dialog);
    expect(LAYER.dialog).toBeLessThan(LAYER.notices);
    expect(LAYER.notices).toBeLessThan(LAYER.popups);
    expect(PAGE_LAYER_LIMIT).toBeLessThan(Math.min(...Object.values(LAYER)));
  });

  it('W00: no z-index of a layer above the page is written anywhere but in LAYER', () => {
    const offending = sourceFiles(SOURCES)
      .filter((path) => !path.endsWith(join('shared', 'ui', 'layers.ts')))
      .flatMap((path) => [...readFileSync(path, 'utf8').matchAll(NUMBERED_LAYER)]
        .filter((match) => Number(match[1]) >= PAGE_LAYER_LIMIT)
        .map((match) => `${relative(SOURCES, path)}: ${match[0]}`));
    expect(offending).toEqual([]);
  });

  it('W00: a menu opened inside a dialog lies above the dialog', async () => {
    const entries: MenuEntry[] = [{ kind: 'action', id: 'edit', label: 'Edit', select: () => undefined }];
    render(defineComponent({
      setup: () => () => h(UiDialog, { open: true, title: 'Dialog', closeLabel: 'Close' },
        { default: () => h(UiMenuButton, { id: 'menu', label: 'Actions', entries }) }),
    }), { global: { plugins: [{ install: installUiKit }], stubs: { transition: false } } }); // the overlay's hooks run
    const opener = screen.getByRole('button', { name: 'Actions' });
    await vi.waitFor(() => expect(opener).toHaveFocus()); // the dialog has opened
    await userEvent.setup().click(opener);
    const entry = await screen.findByRole('menuitem', { name: 'Edit' });
    expect(zIndexOf(screen.getByRole('dialog'))).toBe(LAYER.dialog);
    expect(zIndexOf(entry)).toBeGreaterThan(LAYER.dialog);
    expect(zIndexOf(entry)).toBeGreaterThan(LAYER.notices);
  });
});
