import { render, screen } from '@testing-library/vue';
import { beforeEach, describe, expect, it } from 'vitest';
import { defineComponent, h } from 'vue';
import { useI18n } from 'vue-i18n';
import { resetI18n } from '@/test/app';
import { appI18n, reportedMissingKeys } from './i18n';
import { fillPlaceholders } from './plainText';

/** D20, Q-I18N-5: texts are plain text; the only syntax is {n}. Each case below would be interpreted by vue-i18n. */
const TEXTS: Record<string, string> = {
  'web.test.at': 'Write to info@example.org',
  'web.test.linked': 'See @:web.test.at and @.lower:web.test.at',
  'web.test.pipe': 'one | two | three',
  'web.test.dollar': 'Costs $5 or ${0}',
  'web.test.html': '<b>bold</b> & <script>alert(1)</script>',
  'web.test.apostrophe': "Don't '{0}' quote",
  'web.test.placeholders': '{1} of {0}, again {1}, missing {2}',
  'web.test.braceFree': 'Plain text without any placeholder',
  'web.test.named': 'Hello {name}',
  'web.test.percent': '100 % sure, %s %d',
};

function renderText(key: string, args?: unknown[]) {
  const Probe = defineComponent({
    setup() {
      const { t } = useI18n();
      return () => h('p', { 'data-testid': 'text' }, args === undefined ? t(key) : t(key, args));
    },
  });
  render(Probe, { global: { plugins: [appI18n] } });
  return screen.getByTestId('text');
}

describe('plain-text texts (D20, Q-I18N-5)', () => {
  beforeEach(() => {
    resetI18n();
    appI18n.global.setLocaleMessage('en', TEXTS);
  });

  it.each([
    ['@ (vue-i18n linked messages)', 'web.test.at', 'Write to info@example.org'],
    ['@: linked message syntax', 'web.test.linked', 'See @:web.test.at and @.lower:web.test.at'],
    ['| (vue-i18n plurals)', 'web.test.pipe', 'one | two | three'],
    ['$ and ${…}', 'web.test.dollar', 'Costs $5 or $first'],
    ["' (vue-i18n literal quoting)", 'web.test.apostrophe', "Don't 'first' quote"],
    ['brace-free text', 'web.test.braceFree', 'Plain text without any placeholder'],
    ['named interpolation stays literal', 'web.test.named', 'Hello {name}'],
    ['% sequences', 'web.test.percent', '100 % sure, %s %d'],
  ])('%s comes out literally', (_case, key, expected) => {
    expect(renderText(key, ['first']).textContent).toBe(expected);
  });

  it('< and & are shown as text, never as HTML', () => {
    const text = renderText('web.test.html');
    expect(text.textContent).toBe('<b>bold</b> & <script>alert(1)</script>');
    expect(text.querySelector('b')).toBeNull();
    expect(text.querySelector('script')).toBeNull();
  });

  it('{n} is replaced literally by the list arguments; a missing argument keeps the placeholder', () => {
    expect(renderText('web.test.placeholders', ['A', '@:B|$<i>']).textContent)
      .toBe('@:B|$<i> of A, again @:B|$<i>, missing {2}');
  });

  it('a text used without arguments keeps its placeholders', () => {
    expect(renderText('web.test.placeholders').textContent).toBe('{1} of {0}, again {1}, missing {2}');
  });

  it('Q-I18N-8: a missing key shows the key, never an empty string, and is reported', () => {
    expect(renderText('web.test.doesNotExist').textContent).toBe('web.test.doesNotExist');
    expect(reportedMissingKeys()).toContain('web.test.doesNotExist');
  });

  it('keys are flat: a key that is also the prefix of others is still one text', () => {
    appI18n.global.setLocaleMessage('en', { 'web.nav.booking': 'Book', 'web.nav.booking.more': 'More' });
    expect(renderText('web.nav.booking').textContent).toBe('Book');
  });
});

describe('fillPlaceholders', () => {
  it('fills numbers, ignores objects and leading zeros', () => {
    const args: unknown[] = [3, { toString: () => 'x' }, null];
    expect(fillPlaceholders('{0}/{1}/{2}/{00}/{01}', (index) => args[index])).toBe('3/{1}/{2}/{00}/{01}');
  });
});
