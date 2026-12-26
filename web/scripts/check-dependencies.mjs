/**
 * D10: fails when package-lock.json contains a package that `dependencyRules.mjs` refuses. Always checks when it is run,
 * however it was reached; what others import is in the other file.
 */
import { readFileSync } from 'node:fs';
import { problemsOf } from './dependencyRules.mjs';

const lock = JSON.parse(readFileSync('package-lock.json', 'utf8'));
const problems = problemsOf(lock);
if (problems.length > 0) {
  console.error(`Dependency check failed:\n  ${problems.join('\n  ')}`);
  process.exitCode = 1;
} else {
  console.log(`Dependency check passed (${Object.keys(lock.packages).length - 1} packages).`);
}
