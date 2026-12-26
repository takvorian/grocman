import { describe, expect, it } from 'vitest';
import { ApiError } from '@/api';
import { conflictAtField } from './conflicts';

const FIELDS = { NAME_NOT_UNIQUE: 'name', ABBREVIATION_NOT_UNIQUE: 'abbreviation' };

describe('conflicts at their fields (W00.7)', () => {
  it('W00.7: a conflict without field becomes the field error of its code', async () => {
    const refused = Promise.reject(new ApiError(409, 'ABBREVIATION_NOT_UNIQUE', 'Taken.'));
    await expect(conflictAtField(refused, FIELDS)).rejects.toMatchObject({ status: 409,
      code: 'ABBREVIATION_NOT_UNIQUE', detail: 'Taken.',
      fieldErrors: [{ field: 'abbreviation', code: 'ABBREVIATION_NOT_UNIQUE', message: 'Taken.' }] });
  });

  it('W00.7: answers and every other failure pass unchanged', async () => {
    await expect(conflictAtField(Promise.resolve(7), FIELDS)).resolves.toBe(7);
    for (const error of [new ApiError(409, 'CONCURRENT_MODIFICATION', 'Changed.'), new TypeError('bug'),
      new ApiError(409, 'NAME_NOT_UNIQUE', 'Taken.', [{ field: 'title', code: 'X', message: 'Taken.' }])]) {
      await expect(conflictAtField(Promise.reject(error), FIELDS)).rejects.toBe(error);
    }
  });
});
