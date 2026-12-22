// @vitest-environment node
import { spawnSync } from 'node:child_process';
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath, URL } from 'node:url';
import { afterEach, describe, expect, it } from 'vitest';

const SCRIPT = fileURLToPath(new URL('../scripts/check-bundle.mjs', import.meta.url));
const KILOBYTE = 1000;
const INDEX = '<!doctype html><script type="module" crossorigin src="/assets/index-a.js"></script>';

let directory: string | undefined;

/** A dist/ with the given chunks in assets/: each a code line followed by filler up to its size. */
function dist(chunks: Record<string, { code: string; kilobytes: number }>): string {
  directory = mkdtempSync(join(tmpdir(), 'check-bundle-'));
  mkdirSync(join(directory, 'dist', 'assets'), { recursive: true });
  writeFileSync(join(directory, 'dist', 'index.html'), INDEX);
  for (const [name, { code, kilobytes }] of Object.entries(chunks)) {
    const line = `${code}\n`;
    writeFileSync(join(directory, 'dist', 'assets', name), line.padEnd(kilobytes * KILOBYTE, '/'));
  }
  return directory;
}

function checkBundle(cwd: string): { status: number | null; output: string } {
  const result = spawnSync(process.execPath, [SCRIPT], { cwd, encoding: 'utf8' });
  return { status: result.status, output: `${result.stdout}${result.stderr}` };
}

afterEach(() => {
  if (directory !== undefined) {
    rmSync(directory, { recursive: true, force: true });
    directory = undefined;
  }
});

describe('start-up budget of the bundle check (M1-W0 (1))', () => {
  it('M1-W0 (1) counts the entry chunk and its static imports, transitively, but not a dynamic import', () => {
    const result = checkBundle(dist({
      'index-a.js': { code: 'import{x}from"./shared-b.js";const p=()=>import("./page-d.js");', kilobytes: 150 },
      'shared-b.js': { code: 'import"./vendor-c.js";export const x=1;', kilobytes: 150 },
      'vendor-c.js': { code: 'export const y=2;', kilobytes: 100 },
      'page-d.js': { code: 'export default 3;', kilobytes: 300 },
    }));
    expect(result.output).toContain('start-up JavaScript 400.00 kB of 425.00 kB');
    expect(result.status).toBe(0);
  });

  it('M1-W0 (1) fails with a non-zero exit when the start-up JavaScript exceeds the budget', () => {
    const result = checkBundle(dist({
      'index-a.js': { code: 'import{x}from"./shared-b.js";', kilobytes: 300 },
      'shared-b.js': { code: 'export const x=1;', kilobytes: 126 },
    }));
    expect(result.output).toMatch(/start-up JavaScript 426\.00 kB exceeds the budget of 425\.00 kB/);
    expect(result.output).toContain('assets/index-a.js, assets/shared-b.js');
    expect(result.status).toBe(1);
  });

  it('M1-W0 (1) fails when index.html loads no module script', () => {
    const cwd = dist({ 'index-a.js': { code: 'export {};', kilobytes: 1 } });
    writeFileSync(join(cwd, 'dist', 'index.html'), '<!doctype html>');
    const result = checkBundle(cwd);
    expect(result.output).toContain('index.html: no module script');
    expect(result.status).toBe(1);
  });
});
