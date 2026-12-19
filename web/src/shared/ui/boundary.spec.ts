// @vitest-environment node
import { readdirSync } from 'node:fs';
import { describe, expect, it } from 'vitest';
import { readSource, SOURCE, staticClosure } from '@/test/sources';

/**
 * D10, L3: only the UI kit (src/shared/ui) knows OpenVue. ESLint rejects the imports (components and types); this
 * test also covers what ESLint does not see: CSS classes of OpenVue (`p-…`) and of the icon set (`oi`, `oi-…`) in
 * templates, scripts and styles of all other files.
 */
const OPENVUE_CLASS = /(?<![\w-])p-[a-z][a-z-]*/g;
const ICON_SET_CLASS = /(?<![\w-])oi(?:-[a-z][a-z-]*)?(?![\w-])/g;
const UI_KIT = /^shared\/ui\//;

function applicationFiles(): string[] {
  return readdirSync(SOURCE, { recursive: true }).map(String).map((file) => file.replaceAll('\\', '/'))
    .filter((file) => /\.(ts|vue|css)$/.test(file) && !/\.spec\.ts$/.test(file) && !/^(test|api\/generated)\//.test(file)
      && !UI_KIT.test(file));
}

describe('UI kit boundary (D10, L3)', () => {
  it('no file outside src/shared/ui uses a class of OpenVue or of the icon set', () => {
    const found = applicationFiles().flatMap((file) => [
      ...readSource(file).matchAll(OPENVUE_CLASS), ...readSource(file).matchAll(ICON_SET_CLASS),
    ].map((match) => `${file}: ${match[0]}`));
    expect(found).toEqual([]);
  });

  it('finds such classes (the check itself works)', () => {
    expect('<div class="p-drawer oi oi-user">'.match(OPENVUE_CLASS)).toEqual(['p-drawer']);
    expect('<div class="p-drawer oi oi-user">'.match(ICON_SET_CLASS)).toEqual(['oi', 'oi-user']);
    expect('.help-text, .app-nav__group, .choice'.match(OPENVUE_CLASS)).toBeNull();
  });

  it('the application reaches OpenVue only through src/shared/ui (no other file imports it)', () => {
    const outside = staticClosure(['main.ts']).filter((file) => !UI_KIT.test(file))
      .filter((file) => /from ['"](openvue|@openvue)/.test(readSource(file)));
    expect(outside).toEqual([]);
  });
});
