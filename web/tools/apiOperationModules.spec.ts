// @vitest-environment node
import { readFileSync } from 'node:fs';
import { fileURLToPath, URL } from 'node:url';
import { resolveConfig } from 'vite';
import { describe, expect, it } from 'vitest';
import { operationModule, reexports, requireNoSourceMaps, SDK_MODULE, splitSdk } from './apiOperationModules.ts';

const SDK_FILE = fileURLToPath(new URL('../src/api/generated/sdk.gen.ts', import.meta.url));
const SDK = readFileSync(SDK_FILE, 'utf8');
const VITE_CONFIG = fileURLToPath(new URL('../vite.config.ts', import.meta.url));
const EXPORTED_OPERATION = /^export const (\w+) = /gm;

describe('one module per API operation in the build (M1-W0 (1))', () => {
  it('M1-W0 (1) re-exports every operation of the generated SDK from a module of its own', () => {
    const sdk = splitSdk(SDK);
    const names = [...SDK.matchAll(EXPORTED_OPERATION)].map((match) => match[1]);
    expect([...sdk.operations.keys()]).toEqual(names);
    const module = reexports(SDK_FILE, sdk);
    expect(module).toContain('export { login } from "./sdk.gen.ts?operation=login";');
    expect(module.split('\n')).toHaveLength(names.length);
  });

  it('M1-W0 (1) an operation module is JavaScript with the imports of the SDK and only its own operation', () => {
    const module = operationModule(splitSdk(SDK), 'login');
    expect(module).toContain("from './client.gen'");
    expect(module).toMatch(/export const login = /);
    expect(module).not.toMatch(/export const logout = /);
    expect(module).not.toMatch(/ThrowOnError extends boolean|export type/);
  });

  it('M1-W0 (1) fails loudly on what it does not understand, so a changed generator cannot break the build silently', () => {
    expect(() => splitSdk('import { client } from "./client.gen";\nclient.setConfig({});')).toThrow(/unexpected statement/);
    expect(() => splitSdk('export const a = 1, b = 2;')).toThrow(/unexpected export/);
    expect(() => splitSdk('import type { A } from "./types.gen";')).toThrow(/no operations/);
    expect(() => operationModule(splitSdk(SDK), 'noSuchOperation')).toThrow(/no operation noSuchOperation/);
  });

  it('M1-W0 (1) rejects an exported variable that is not a constant', () => {
    expect(() => splitSdk('export let login = () => 1;')).toThrow(/unexpected export/);
    expect(() => splitSdk('export var login = () => 1;')).toThrow(/unexpected export/);
  });

  it('M1-W0 (1) rejects an operation that refers to another one, which its own module would not hold', () => {
    expect(() => splitSdk('export const reviewA = (o) => o;\nexport const reviewB = (o) => reviewA(o);'))
      .toThrow(/operation reviewB refers to reviewA/);
    expect(() => splitSdk('export const a = (o) => o.b;\nexport const b = () => ({ a: 1 });')).not.toThrow();
  });

  it('M1-W0 (1) fails the build when source maps are switched on, as the pieces carry none', () => {
    expect(() => {
      requireNoSourceMaps(false);
    }).not.toThrow();
    for (const setting of [true, 'inline', 'hidden'] as const) {
      expect(() => {
        requireNoSourceMaps(setting);
      }).toThrow(/no source maps/);
    }
  });

  it('M1-W0 (1) the build of the application (vite.config.ts) uses the split and refuses source maps', async () => {
    const config = await resolveConfig({ configFile: VITE_CONFIG }, 'build');
    expect(config.plugins.map((plugin) => plugin.name)).toContain('grocman:api-operation-modules');
    await expect(resolveConfig({ configFile: VITE_CONFIG, build: { sourcemap: true } }, 'build'))
      .rejects.toThrow(/no source maps/);
  });

  it('M1-W0 (1) applies to the generated SDK only', () => {
    expect(SDK_MODULE.test(SDK_FILE)).toBe(true);
    expect(SDK_MODULE.test(SDK_FILE.replace('sdk.gen.ts', 'types.gen.ts'))).toBe(false);
  });
});
