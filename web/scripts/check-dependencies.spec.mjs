import { describe, expect, it } from 'vitest';
import { isAccepted } from './check-dependencies.mjs';

describe('licences of the dependencies (D10)', () => {
  it.each([
    ['MIT', true], ['Apache-2.0', true], ['BSL-1.1', false], ['UNKNOWN', false],
    ['(Unlicense OR Apache-2.0)', true], ['Unlicense OR BSL-1.1', false], ['MIT OR BSL-1.1', true],
    ['MIT AND ISC', true], ['MIT AND BSL-1.1', false], ['(BSL-1.1 AND MIT)', false],
    ['(BSL-1.1 OR (MIT AND ISC))', true], ['MIT AND (BSL-1.1 OR ISC)', true], ['MIT AND (BSL-1.1 OR Unlicense)', false],
    ['MIT OR BSL-1.1 AND BSL-1.1', true], ['BSL-1.1 AND BSL-1.1 OR MIT', true], ['BSL-1.1 AND (MIT OR ISC)', false],
  ])('D10: %s is accepted: %s', (licence, accepted) => {
    expect(isAccepted(licence)).toBe(accepted);
  });

  it.each([
    '', '(MIT', '(MIT ISC', 'MIT)', 'MIT OR', 'OR MIT', 'MIT ISC', 'MIT or ISC', '(MIT OR ISC', 'MIT OR ()', 'MIT WITH Some-exception',
    'MIT/ISC', 'MIT, ISC', 'SEE LICENSE IN LICENSE.md',
  ])('D10: "%s" cannot be understood and is not accepted', (licence) => {
    expect(isAccepted(licence)).toBe(false);
  });
});
