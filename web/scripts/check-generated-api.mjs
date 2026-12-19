/**
 * Fails when the committed client in src/api/generated differs from a fresh generation out of
 * ../backend/openapi/openapi.json (missing, extra or changed files). Fix: npm run generate:api, commit the result.
 */
import { mkdtempSync, readdirSync, readFileSync, rmSync, statSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join, relative } from 'node:path';
import { createClient } from '@hey-api/openapi-ts';
import { apiClientConfig, GENERATED_API_DIRECTORY } from '../openapi-ts.config.js';

function filesBelow(directory) {
  return readdirSync(directory, { recursive: true })
    .map((entry) => join(directory, String(entry)))
    .filter((path) => statSync(path).isFile())
    .map((path) => relative(directory, path).replaceAll('\\', '/'))
    .sort();
}

function contentOf(path) {
  return readFileSync(path, 'utf8').replaceAll('\r\n', '\n');
}

const fresh = mkdtempSync(join(tmpdir(), 'grocman-api-'));
try {
  await createClient({ ...apiClientConfig, output: { path: fresh }, logs: { file: false, level: 'silent' } });
  const expected = filesBelow(fresh);
  const committed = filesBelow(GENERATED_API_DIRECTORY);
  const differences = [
    ...expected.filter((file) => !committed.includes(file)).map((file) => `missing: ${file}`),
    ...committed.filter((file) => !expected.includes(file)).map((file) => `not generated: ${file}`),
    ...expected.filter((file) => committed.includes(file)
      && contentOf(join(fresh, file)) !== contentOf(join(GENERATED_API_DIRECTORY, file))).map((file) => `changed: ${file}`),
  ];
  if (differences.length > 0) {
    console.error(`The generated API client is out of date (run npm run generate:api):\n  ${differences.join('\n  ')}`);
    process.exitCode = 1;
  } else {
    console.log(`Generated API client is up to date (${expected.length} files).`);
  }
} finally {
  rmSync(fresh, { recursive: true, force: true });
}
