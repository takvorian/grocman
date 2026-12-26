import type { Api } from './api';

export type Language = 'en' | 'de';
export const LANGUAGES: readonly Language[] = ['en', 'de'];

/** The text of a key in one language, its placeholders `{0}`, `{1}` … replaced as the application does. */
export type Translate = (key: string, args?: readonly (string | number)[]) => string;

interface TextKey {
  key: string;
  texts: { language: string; text?: string }[];
}

const PLACEHOLDER = /\{(\d+)\}/g;

function translator(language: Language, texts: ReadonlyMap<string, string>): Translate {
  return (key, args = []) => {
    const text = texts.get(key);
    if (text === undefined) {
      throw new Error(`The application has no text "${key}" in "${language}"`);
    }
    return text.replace(PLACEHOLDER, (placeholder, index: string) => {
      const value = args[Number(index)];
      if (value === undefined) {
        throw new Error(`The text "${key}" needs a value for ${placeholder}`);
      }
      return String(value);
    });
  };
}

/** What the web UI gets with the session of `api`: before sign-in only the texts of the sign-in page. */
export async function loadWebTexts(api: Api, language: Language): Promise<Translate> {
  return translator(language, new Map(Object.entries(await webTexts(api, language))));
}

function webTexts(api: Api, language: Language): Promise<Record<string, string>> {
  return api.get(`/i18n/${language}`, { scope: 'web' });
}

/** The texts of the application in every language of the tests, and the names of the languages. */
export class Texts {
  private constructor(
    private readonly translators: ReadonlyMap<Language, Translate>,
    private readonly names: ReadonlyMap<string, string>,
  ) {}

  /** Also the messages of the server (`server.…`), which only a user who maintains the texts may read. */
  static async load(administrator: Api): Promise<Texts> {
    const [serverTexts, languages] = await Promise.all([
      administrator.getAll<TextKey>('/i18n/texts', { scope: 'server' }),
      administrator.getAll<{ code: string; name: string }>('/i18n/languages'),
    ]);
    const translators = await Promise.all(LANGUAGES.map(async (language) => {
      const texts = new Map(Object.entries(await webTexts(administrator, language)));
      for (const { key, texts: translations } of serverTexts) {
        const text = translations.find((translation) => translation.language === language)?.text;
        if (text !== undefined) {
          texts.set(key, text);
        }
      }
      return [language, translator(language, texts)] as const;
    }));
    return new Texts(new Map(translators), new Map(languages.map(({ code, name }) => [code, name])));
  }

  in(language: Language): Translate {
    return required(this.translators.get(language), language);
  }

  /** The name of a language as the language switcher shows it. */
  nameOf(language: Language): string {
    return required(this.names.get(language), language);
  }
}

function required<T>(value: T | undefined, language: Language): T {
  if (value === undefined) {
    throw new Error(`The application does not have the language "${language}"`);
  }
  return value;
}
