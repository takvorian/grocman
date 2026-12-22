import type {
  LanguageDetailsResponse, TextChangeRequest, TextKeyResponse, TextResetRequest, TextResponse,
} from '@/api';
import { jsonResponse, noContent, problemResponse, type FakeServer } from './fakeServer';
import { deliveredTexts } from './shippedTexts';

/**
 * The i18n maintenance endpoints of the backend (W25) for tests of the texts feature: languages, the text table with
 * its filters and paging, save with versions and the placeholder rule (Q-I18N-5), reset, export, import (all or
 * nothing) and the delivery of the web texts, which follows every change (W25.5) with a new ETag.
 */
export interface StoredText {
  text: string;
  version: number;
  /** The shipped default; absent where nothing is shipped for the language. */
  defaultText?: string;
}

export const TEXTS_PATH = '/api/v1/i18n/texts';
const PLACEHOLDER = /\{(0|[1-9]\d{0,8})\}/g;
/** A text containing this is refused by the fake with a field error (a rule the client does not know). */
export const SERVER_REFUSED = 'NUL';

function placeholders(text: string): string {
  return [...new Set([...text.matchAll(PLACEHOLDER)].map((match) => Number(match[1])))].sort().join(',');
}

function validPattern(text: string): boolean {
  return !/[{}]/.test(text.replace(PLACEHOLDER, ''));
}

export class TextsBackend {
  languages: LanguageDetailsResponse[] = [
    { code: 'en', name: 'English', active: true, defaultLanguage: true, shipped: true, version: 0 },
    { code: 'de', name: 'Deutsch', active: true, defaultLanguage: false, shipped: true, version: 0 },
  ];
  /** key → language → text. */
  readonly texts = new Map<string, Map<string, StoredText>>();
  /** Raised on every change: the ETag of the delivered texts. */
  generation = 1;

  constructor() {
    this.put('web.nav.stock', 'en', 'Stock', 'Stock');
    this.put('web.nav.stock', 'de', 'Bestand', 'Bestand');
    this.put('web.texts.title', 'en', 'Languages & texts', 'Languages & texts');
    this.put('web.texts.title', 'de', 'Sprachen & Texte', 'Sprachen & Texte');
    this.put('web.list.count', 'en', 'Entries: {0}', 'Entries: {0}');
    this.put('web.list.count', 'de', 'Einträge: {0}', 'Einträge: {0}');
    this.put('server.mail.chill', 'en', 'GrocMan: {0} item(s) need chilling', 'GrocMan: {0} item(s) need chilling');
    this.put('web.nav.shopping', 'en', 'Shopping', 'Shopping');
    this.put('web.nav.shopping', 'de', 'Einkaufen', 'Einkauf');
    this.put('android.demo.hostile', 'en', '<b>x</b> @:web.nav.stock {0} | {1} $t', '<b>x</b> @:web.nav.stock {0} | {1} $t');
  }

  put(key: string, language: string, text: string, defaultText?: string, version = 0): void {
    const entries = this.texts.get(key) ?? new Map<string, StoredText>();
    entries.set(language, { text, version, ...(defaultText === undefined ? {} : { defaultText }) });
    this.texts.set(key, entries);
  }

  entry(key: string, language: string): TextResponse {
    const stored = this.texts.get(key)?.get(language);
    if (stored === undefined) {
      return { key, language, status: 'MISSING' };
    }
    return { key, language, text: stored.text, version: stored.version,
      status: stored.text === stored.defaultText ? 'DEFAULT' : 'MODIFIED',
      ...(stored.defaultText === undefined ? {} : { defaultText: stored.defaultText }) };
  }

  /** English first, then by code (as the server). */
  private ordered(codes: readonly string[]): string[] {
    return [...codes].sort((left, right) => Number(right === 'en') - Number(left === 'en') || left.localeCompare(right));
  }

  list(url: URL): Response {
    const query = url.searchParams;
    const requested = query.getAll('language');
    const shown = this.ordered(requested.length > 0 ? requested : this.languages.map((language) => language.code));
    if (shown.some((code) => !this.languages.some((language) => language.code === code))) {
      return problemResponse(400, 'VALIDATION_FAILED', 'Invalid.',
        { errors: [{ field: 'language', code: 'LANGUAGE_UNKNOWN', message: 'Unknown language.' }] });
    }
    const search = (query.get('search') ?? '').toLowerCase();
    const scope = query.get('scope');
    const area = query.get('area');
    const descending = query.get('sort') === 'key,desc';
    const rows: TextKeyResponse[] = [...this.texts.keys()].sort()
      .filter((key) => (scope === null || key.startsWith(`${scope}.`)) && (area === null || key.split('.')[1] === area))
      .map((key) => ({ key, texts: shown.map((language) => this.entry(key, language)) }))
      .filter((row) => search === '' || row.key.toLowerCase().includes(search)
        || row.texts.some((entry) => entry.text?.toLowerCase().includes(search)))
      .filter((row) => query.get('missing') !== 'true' || row.texts.some((entry) => entry.status === 'MISSING'))
      .filter((row) => query.get('modified') !== 'true' || row.texts.some((entry) => entry.status === 'MODIFIED'));
    if (descending) {
      rows.reverse();
    }
    const page = Number(query.get('page') ?? 0);
    const size = Number(query.get('size') ?? 50);
    return jsonResponse({ content: rows.slice(page * size, (page + 1) * size), page, size, totalElements: rows.length });
  }

  /** `GET /texts/areas`: per surface and area the number of keys. */
  private areas(): Response {
    const counts = new Map<string, number>();
    for (const key of this.texts.keys()) {
      const area = key.split('.').slice(0, 2).join('.');
      counts.set(area, (counts.get(area) ?? 0) + 1);
    }
    return jsonResponse([...counts].sort(([left], [right]) => left.localeCompare(right)).map(([path, keyCount]) => {
      const [scope, area] = path.split('.');
      return { scope, area, keyCount };
    }));
  }

  private english(key: string): string | undefined {
    const stored = this.texts.get(key)?.get('en');
    return stored?.defaultText ?? stored?.text;
  }

  /** The rules of the server for one text (field errors as `field`). */
  private violation(field: string, key: string, text: string): { field: string; code: string; message: string }[] {
    if (text.trim() === '') {
      return [{ field, code: 'NOT_BLANK', message: 'Must not be blank.' }];
    }
    if (text.includes(SERVER_REFUSED)) {
      return [{ field, code: 'STORABLE_TEXT', message: 'The text contains characters that cannot be stored.' }];
    }
    if (!validPattern(text)) {
      return [{ field, code: 'TEXT_PATTERN_INVALID', message: 'Braces only in placeholders.' }];
    }
    if (placeholders(text) !== placeholders(this.english(key) ?? '')) {
      return [{ field, code: 'PLACEHOLDER_MISMATCH', message: `Placeholders must be: ${placeholders(this.english(key) ?? '')}` }];
    }
    return [];
  }

  async save(request: Request): Promise<Response> {
    const body = await request.json() as { texts: TextChangeRequest[] };
    // As the server (TextMaintenanceService.save): the text's rules first; then a version that does not match, one
    // for a missing text, or none for an existing text (someone created it meanwhile) is a 409.
    const errors = body.texts.flatMap((change, index) => this.violation(`texts[${index}].text`, change.key,
      change.text));
    if (errors.length > 0) {
      return problemResponse(400, 'VALIDATION_FAILED', 'Invalid input.', { errors });
    }
    for (const change of body.texts) {
      const stored = this.texts.get(change.key)?.get(change.language);
      if (stored === undefined ? change.version !== undefined : stored.version !== change.version) {
        return problemResponse(409, 'CONCURRENT_MODIFICATION', 'Changed meanwhile.');
      }
    }
    const saved = body.texts.map((change) => {
      const stored = this.texts.get(change.key)?.get(change.language);
      this.put(change.key, change.language, change.text, stored?.defaultText, stored === undefined ? 0 : stored.version + 1);
      return this.entry(change.key, change.language);
    });
    this.generation += 1;
    return jsonResponse({ texts: saved });
  }

  async reset(request: Request): Promise<Response> {
    const body = await request.json() as { texts: TextResetRequest[] };
    const result: TextResponse[] = [];
    for (const reset of body.texts) {
      const stored = this.texts.get(reset.key)?.get(reset.language);
      if (stored?.version !== reset.version) {
        return problemResponse(409, 'CONCURRENT_MODIFICATION', 'Changed meanwhile.');
      }
      if (stored.defaultText === undefined) {
        this.texts.get(reset.key)?.delete(reset.language);
      } else {
        this.put(reset.key, reset.language, stored.defaultText, stored.defaultText, stored.version + 1);
      }
      result.push(this.entry(reset.key, reset.language));
    }
    this.generation += 1;
    return jsonResponse({ texts: result });
  }

  /** What GET /i18n/{locale}?scope=web delivers: shipped texts, overridden by the stored ones, English underneath. */
  delivered(language: string, signedIn: boolean): Record<string, string> {
    const shipped = { ...deliveredTexts('en', signedIn), ...(language === 'de' ? deliveredTexts('de', signedIn) : {}) };
    for (const [key, entries] of this.texts) {
      const visible = key.startsWith('web.') || key.startsWith('common.');
      const text = entries.get(language)?.text ?? entries.get('en')?.text;
      if (visible && text !== undefined && (signedIn || key.startsWith('web.login.'))) {
        shipped[key] = text;
      }
    }
    return shipped;
  }

  install(server: FakeServer): void {
    // registered first, so that the fixed paths below (maintenance, progress) take precedence
    server.on('GET', /^\/api\/v1\/i18n\/languages\/([^/]+)$/, (_request, match) => {
      const language = this.languages.find((candidate) => candidate.code === match[1]);
      return language === undefined ? problemResponse(404, 'LANGUAGE_NOT_FOUND', 'Unknown language.')
        : jsonResponse(language);
    });
    server.on('GET', TEXTS_PATH, (request) => this.list(new URL(request.url)));
    server.on('GET', `${TEXTS_PATH}/areas`, () => this.areas());
    server.on('PATCH', TEXTS_PATH, (request) => this.save(request));
    server.on('POST', `${TEXTS_PATH}/reset`, (request) => this.reset(request));
    server.on('GET', `${TEXTS_PATH}/export`, (request) => this.export(new URL(request.url)));
    server.on('POST', `${TEXTS_PATH}/import`, (request) => this.importFile(request));
    server.on('GET', '/api/v1/i18n/languages', () => {
      const active = [...this.languages].sort((left, right) => left.code.localeCompare(right.code))
        .filter((language) => language.active)
        .map((language) => ({ code: language.code, name: language.name, active: language.active,
          defaultLanguage: language.defaultLanguage, shipped: language.shipped }));
      return jsonResponse({ content: active, page: 0, size: 500, totalElements: active.length });
    });
    server.on('GET', '/api/v1/i18n/languages/maintenance', (request) => {
      const sort = new URL(request.url).searchParams.get('sort');
      const sorted = [...this.languages].sort((left, right) => left.code.localeCompare(right.code));
      if (sort === 'code,desc') {
        sorted.reverse();
      }
      return jsonResponse({ content: sorted, page: 0, size: 500, totalElements: sorted.length });
    });
    server.on('GET', '/api/v1/i18n/languages/progress', () => {
      const total = [...this.texts.values()].filter((entries) => entries.has('en')).length;
      const content = this.ordered(this.languages.map((language) => language.code)).map((code) => {
        const translated = [...this.texts.values()].filter((entries) => entries.has(code)).length;
        return { code, translated, total, percent: Math.floor((translated * 100) / total) };
      });
      return jsonResponse({ content, page: 0, size: content.length, totalElements: content.length });
    });
    server.on('POST', '/api/v1/i18n/languages', (request) => this.createLanguage(request));
    server.on('PUT', /^\/api\/v1\/i18n\/languages\/([^/]+)$/, (request, match) => this.updateLanguage(request,
      match[1] as string));
    server.on('DELETE', /^\/api\/v1\/i18n\/languages\/([^/]+)$/, (_request, match) => this.deleteLanguage(match[1] as string));
    server.on('GET', /^\/api\/v1\/i18n\/([a-z]{2}(?:-[A-Z]{2})?)$/, (request, match) => {
      const code = match[1] as string;
      if (!this.languages.some((language) => language.code === code && language.active)) {
        return problemResponse(404, 'LANGUAGE_NOT_FOUND', 'Unknown language.');
      }
      const signedIn = server.user !== null;
      const entityTag = `"${code}-${signedIn}-${this.generation}"`;
      if (request.headers.get('If-None-Match') === entityTag) {
        return new Response(null, { status: 304, headers: { ETag: entityTag } });
      }
      return jsonResponse(this.delivered(code, signedIn), { headers: { ETag: entityTag } });
    });
  }

  private export(url: URL): Response {
    const language = url.searchParams.get('language') ?? '';
    const entries = [...this.texts.keys()].sort().map((key) => [key, this.texts.get(key)?.get(language)?.text ?? '']);
    if (url.searchParams.get('format') === 'json') {
      return new Response(JSON.stringify(Object.fromEntries(entries), null, 2),
        { headers: { 'Content-Type': 'application/json', 'Content-Disposition': `attachment; filename="texts_${language}.json"` } });
    }
    return new Response(entries.map(([key, text]) => `${key}=${text}`).join('\n'), { headers: {
      'Content-Type': 'text/plain;charset=UTF-8', 'Content-Disposition': `attachment; filename="texts_${language}.properties"` } });
  }

  private parse(content: string, json: boolean): [string, string][] | undefined {
    if (json) {
      try {
        const parsed = JSON.parse(content) as unknown;
        return typeof parsed === 'object' && parsed !== null ? Object.entries(parsed as Record<string, string>) : undefined;
      } catch {
        return undefined;
      }
    }
    const lines = content.split('\n').filter((line) => line.trim() !== '' && !line.startsWith('#'));
    return lines.every((line) => line.includes('=')) ? lines.map((line) => [line.substring(0, line.indexOf('=')),
      line.substring(line.indexOf('=') + 1)]) : undefined;
  }

  async importFile(request: Request): Promise<Response> {
    const language = new URL(request.url).searchParams.get('language') ?? '';
    const entries = this.parse(await request.text(), (request.headers.get('Content-Type') ?? '').includes('json'));
    if (entries === undefined) {
      return problemResponse(400, 'VALIDATION_FAILED', 'Invalid input.',
        { errors: [{ field: 'content', code: 'IMPORT_UNREADABLE', message: 'The file cannot be read.' }] });
    }
    const known = entries.filter(([key]) => this.texts.get(key)?.has('en') === true);
    const filled = known.filter(([, text]) => text !== '');
    const changes = filled.filter(([key, text]) => this.texts.get(key)?.get(language)?.text !== text);
    const errors = changes.flatMap(([key, text]) => this.violation(key, key, text));
    if (errors.length > 0) {
      return problemResponse(400, 'VALIDATION_FAILED', 'Invalid input.', { errors });
    }
    changes.forEach(([key, text]) => {
      const stored = this.texts.get(key)?.get(language);
      this.put(key, language, text, stored?.defaultText, (stored?.version ?? -1) + 1);
    });
    this.generation += 1;
    return jsonResponse({ changed: changes.length, unchanged: filled.length - changes.length,
      skipped: known.length - filled.length, unknownKeys: entries.length - known.length });
  }

  private async createLanguage(request: Request): Promise<Response> {
    const body = await request.json() as { code: string; name: string; active: boolean };
    if (this.languages.some((language) => language.code === body.code)) {
      return problemResponse(409, 'LANGUAGE_EXISTS', 'The language exists already.',
        { errors: [{ field: 'code', code: 'LANGUAGE_EXISTS', message: 'The language exists already.' }] });
    }
    const created = { code: body.code, name: body.name, active: body.active, defaultLanguage: false, shipped: false,
      version: 0 };
    this.languages.push(created);
    this.generation += 1;
    return jsonResponse(created, { status: 201 });
  }

  private async updateLanguage(request: Request, code: string): Promise<Response> {
    const body = await request.json() as { name: string; active: boolean; defaultLanguage: boolean; version: number };
    const language = this.languages.find((candidate) => candidate.code === code);
    if (language === undefined) {
      return problemResponse(404, 'LANGUAGE_NOT_FOUND', 'Unknown language.');
    }
    if (language.version !== body.version) {
      return problemResponse(409, 'CONCURRENT_MODIFICATION', 'Changed meanwhile.');
    }
    if (code === 'en' && !body.active) {
      return problemResponse(422, 'LANGUAGE_FALLBACK_REQUIRED', 'English is the fallback and stays active.');
    }
    if ((language.defaultLanguage || body.defaultLanguage) && (!body.active || !body.defaultLanguage)) {
      return problemResponse(422, 'LANGUAGE_DEFAULT_REQUIRED', 'The default language must stay active.');
    }
    if (body.defaultLanguage) {
      this.languages.forEach((candidate) => {
        if (candidate.defaultLanguage && candidate !== language) {
          candidate.defaultLanguage = false;
          candidate.version += 1;
        }
      });
    }
    Object.assign(language, { name: body.name, active: body.active, defaultLanguage: body.defaultLanguage,
      version: language.version + 1 });
    this.generation += 1;
    return jsonResponse(language);
  }

  private deleteLanguage(code: string): Response {
    if (this.languages.some((language) => language.code === code && language.shipped)) {
      return problemResponse(422, code === 'en' ? 'LANGUAGE_FALLBACK_REQUIRED' : 'LANGUAGE_SHIPPED',
        'A shipped language cannot be deleted; deactivate it instead.');
    }
    this.languages = this.languages.filter((language) => language.code !== code);
    this.generation += 1;
    return noContent();
  }
}

export function installTextsBackend(server: FakeServer): TextsBackend {
  const backend = new TextsBackend();
  backend.install(server);
  return backend;
}
