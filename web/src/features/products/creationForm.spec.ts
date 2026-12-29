import { describe, expect, it } from 'vitest';
import { creationRules, missingForPreview, NEW_CREATION, takenOverParts, type CreationForm } from './creationForm';

const NUTRITION = { ...NEW_CREATION.nutrition, refAmount: '100', refUnitId: '1', energyKcal: '535', sugar: '57' };
const VALUES: CreationForm = { ...NEW_CREATION, nutrition: NUTRITION };

describe('what keeps the server from being asked about the first stock (W05.4, D66)', () => {
  const none = () => undefined;
  const paths = Object.keys(creationRules(none, none, none, [() => none, none, none]))
    .filter((path) => !path.startsWith('initialStock'));
  it.each(paths)('W05.4: %s has a name on the page', (path) => {
    expect(missingForPreview({ invalidFields: () => [path.replace('[]', '[0]')] })).toHaveLength(1);
  });
});

describe('what is taken over from the barcode search (W05.3)', () => {
  it.each([
    { path: 'name', part: 'web.products.name' },
    { path: 'productGroupId', part: 'web.products.group' },
    { path: 'description', part: 'web.products.description' },
    { path: 'nutrition.energyKcal', part: 'web.products.nutrition.title' },
    { path: 'nutrition.sugar', part: 'web.products.nutrition.title' },
    { path: 'nutrition.refAmount', part: 'web.products.nutrition.title' },
    { path: 'nutrition.refUnitId', part: 'web.products.nutrition.title' },
    { path: 'barcodes[0].amount', part: 'web.products.barcodes.content' },
    { path: 'barcodes[0].unitId', part: 'web.products.barcodes.content' },
  ])('D34, W05.3: $path alone unchanged is the part $part', ({ path, part }) => {
    expect(takenOverParts(VALUES, (found) => found === path)).toEqual([part]);
  });

  it('D34, W05.3: nothing unchanged is nothing taken over', () => {
    expect(takenOverParts(VALUES, () => false)).toEqual([]);
  });

  it('FM-NU-1, D34: the reference of a table without values is not saved, so not taken over', () => {
    const values = { ...VALUES, nutrition: { ...NUTRITION, energyKcal: '', sugar: '' } };
    expect(takenOverParts(values, (found) => found.startsWith('nutrition.ref'))).toEqual([]);
  });
});
