// @vitest-environment node
import { existsSync, mkdirSync, mkdtempSync, readdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join, resolve } from 'node:path';
import { describe, expect, it } from 'vitest';
import { readSource } from '@/test/sources';
import { COMPONENT_TOKENS, GrocmanPreset } from './theme';

/**
 * M1-W0 (1), D10: the preset carries the Aura tokens of exactly the OpenVue components the UI kit uses, directly or
 * through another component (Select uses VirtualScroller, Button uses Badge, …). A missing entry would leave a
 * component without its tokens; the whole Aura preset would put the tokens of every component into the entry chunk.
 */
const OPENVUE = resolve(process.cwd(), 'node_modules/openvue');
const AURA = resolve(process.cwd(), 'node_modules/@openvue/themes/aura');
const COMPONENT_IMPORT = /(?:from\s+|import\(\s*)['"]openvue\/([a-z]+)['"]/g;

const UI_KIT = resolve(process.cwd(), 'src/shared/ui');

/** Every source file below `directory` (sub-folders too) as a path relative to it, without the tests. */
function sourceFiles(directory: string): string[] {
  return readdirSync(directory, { recursive: true }).map((file) => String(file).replaceAll('\\', '/'))
    .filter((file) => /\.(ts|vue)$/.test(file) && !file.endsWith('.spec.ts'));
}

function uiKitFiles(): string[] {
  return sourceFiles(UI_KIT).map((file) => `shared/ui/${file}`);
}

function importedComponents(code: string): string[] {
  return [...code.matchAll(COMPONENT_IMPORT)].map((match) => match[1] as string);
}

function withUsedComponents(roots: readonly string[]): Set<string> {
  const seen = new Set<string>();
  const pending = [...roots];
  while (pending.length > 0) {
    const component = pending.pop() as string;
    const module = join(OPENVUE, component, 'index.mjs');
    if (!seen.has(component) && existsSync(module)) {
      seen.add(component);
      pending.push(...importedComponents(readFileSync(module, 'utf8')));
    }
  }
  return seen;
}

describe('theme preset (M1-W0 (1), D10)', () => {
  it('M1-W0 (1) holds the tokens of every OpenVue component the UI kit uses, and of no other', () => {
    const direct = uiKitFiles().flatMap((file) => importedComponents(readSource(file)));
    const themed = [...withUsedComponents(direct)].filter((component) => existsSync(join(AURA, component))).sort();
    expect(direct).toContain('select'); // the dynamic import of UiSelect is found
    expect(Object.keys(COMPONENT_TOKENS).sort()).toEqual(themed);
    expect(GrocmanPreset).toMatchObject({ components: COMPONENT_TOKENS });
  });

  it('M1-W0 (1) finds the components of the UI kit in sub-folders too', () => {
    const directory = mkdtempSync(join(tmpdir(), 'ui-kit-'));
    try {
      mkdirSync(join(directory, 'field', 'date'), { recursive: true });
      for (const file of ['UiA.vue', 'field/date/UiB.vue', 'field/b.ts', 'field/b.spec.ts', 'tokens.css']) {
        writeFileSync(join(directory, file), '');
      }
      expect(sourceFiles(directory).sort()).toEqual(['UiA.vue', 'field/b.ts', 'field/date/UiB.vue']);
    } finally {
      rmSync(directory, { recursive: true, force: true });
    }
  });
});
