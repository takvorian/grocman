import type { useFormat } from '@/shared/format';
import { enumKey, type Translate } from '@/shared/i18n';
import type { BarcodeService, LookupField, ServiceTest } from './servicesApi';

type Format = ReturnType<typeof useFormat>;
type Suggestion = NonNullable<ServiceTest['suggestion']>;
type Nutrition = NonNullable<Suggestion['nutrition']>;

/** A labelled line of the result; without `value` the service did not tell it. */
export interface ResultLine {
  label: string;
  value: string | undefined;
  /** Where an own service was told to look. */
  path?: string | undefined;
}

/** FM-BC-6: every configured path with what was found there, and what else the service told. */
export function valueLines(service: BarcodeService, { values }: ServiceTest, t: Translate): ResultLine[] {
  const found = new Map(values.map(({ lookupField, value }) => [lookupField, value]));
  const paths = new Map(service.paths.map(({ lookupField, path }) => [lookupField, path]));
  return [...new Set([...paths.keys(), ...found.keys()])].map((field) =>
    ({ label: t(enumKey('LookupField', field)), value: found.get(field), path: paths.get(field) }));
}

const GRAMS = 'g';
const NUTRIENTS: readonly [LookupField, Exclude<keyof Nutrition, 'reference' | 'statedReference' | 'energyKcal'>][] = [
  ['FAT', 'fat'],
  ['SATURATED_FAT', 'saturatedFat'],
  ['CARBOHYDRATES', 'carbohydrates'],
  ['SUGAR', 'sugar'],
  ['FIBRE', 'fibre'],
  ['PROTEIN', 'protein'],
  ['SALT', 'salt'],
];

function nutritionLines(nutrition: Nutrition, t: Translate, format: Format): ResultLine[] {
  const { reference, statedReference, energyKcal } = nutrition;
  return [
    { label: t('web.barcodeSettings.test.reference'), value: format.amount(reference.amount, reference.unit.abbreviation) },
    { label: t('web.barcodeSettings.test.statedReference'),
      value: statedReference === undefined ? undefined : t(enumKey('StatedReference', statedReference)) },
    { label: t(enumKey('LookupField', 'ENERGY_KCAL')),
      value: energyKcal === undefined ? undefined : format.number(energyKcal) },
    ...NUTRIENTS.map(([field, property]) => {
      const amount = nutrition[property];
      return { label: t(enumKey('LookupField', field)),
        value: amount === undefined ? undefined : format.amount(amount, GRAMS) };
    }),
  ];
}

/** FM-BC-2: what the creation of a food would be offered, only what there is. */
export function suggestionLines(suggestion: Suggestion, t: Translate, format: Format): ResultLine[] {
  const { name, brand, content, contentText, category, productGroup, nutrition, pictureAddress, source } = suggestion;
  const { dataLicence, pictureLicence, productAddress, service } = source;
  return [
    { label: t(enumKey('LookupField', 'NAME')), value: name },
    { label: t(enumKey('LookupField', 'BRAND')), value: brand },
    { label: t(enumKey('LookupField', 'CONTENT')),
      value: content === undefined ? undefined : format.amount(content.amount, content.unit.abbreviation) },
    { label: t('web.barcodeSettings.test.contentText'), value: contentText },
    { label: t(enumKey('LookupField', 'CATEGORY')), value: category },
    { label: t('web.barcodeSettings.test.productGroup'), value: productGroup?.name },
    ...(nutrition === undefined ? [] : nutritionLines(nutrition, t, format)),
    { label: t(enumKey('LookupField', 'PICTURE')), value: pictureAddress },
    { label: t(enumKey('LookupField', 'PRODUCT_PAGE')), value: productAddress },
    { label: t('web.barcodeSettings.service.source'), value: service },
    { label: t('web.barcodeSettings.service.dataLicence'), value: dataLicence?.name },
    { label: t('web.barcodeSettings.service.pictureLicence'), value: pictureLicence?.name },
  ].filter(({ value }) => value !== undefined);
}

/** The outcome in one sentence, also read by screen readers: "4001724819806: found". */
export function outcomeText(barcode: string, { result, failure }: ServiceTest, t: Translate): string {
  const outcome = t(enumKey('AttemptResult', result));
  return failure === undefined ? t('web.barcodeSettings.test.outcome', [barcode, outcome])
    : t('web.barcodeSettings.test.outcomeFailed', [barcode, outcome, t(enumKey('LookupFailure', failure))]);
}
