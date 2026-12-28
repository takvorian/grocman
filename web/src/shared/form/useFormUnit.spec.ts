import { describe, expect, it, vi } from 'vitest';
import { ApiError, ErrorCode } from '@/api';
import { setUpApp, withSetup } from '@/test/app';
import { useForm } from './useForm';
import { required } from './validators';

interface Values {
  name: string;
  note?: string;
}

function conflict(): ApiError {
  return new ApiError(409, ErrorCode.CONCURRENT_MODIFICATION, 'Changed.');
}

describe('useForm without a page (W00.7)', () => {
  it('W00.7: load replaces the values: a property the new state lacks is gone, and the form is not dirty', () => {
    setUpApp();
    const form = withSetup(() => useForm<Values>({ id: 'f', initial: { name: '' }, save: vi.fn() }));
    form.load({ name: 'a', note: 'x' }, 1);
    form.load({ name: 'a' }, 2);
    expect(form.values).toEqual({ name: 'a' });
    expect(form.dirty.value).toBe(false);
  });

  it('W00.7, Q-I18N-3: rebase takes a newer state; changed fields keep input and messages, the others follow',
    async () => {
      setUpApp();
      const save = vi.fn().mockRejectedValue(new ApiError(400, ErrorCode.VALIDATION_FAILED, 'Invalid.', [
        { field: 'lines[0].amount', code: 'AMOUNT', message: 'Too much.' }]));
      const form = withSetup(() => useForm<{ name: string; note: string; lines: { amount: string }[] }>({
        id: 'f', initial: { name: '', note: '', lines: [] }, rules: { name: [required()] }, save }));
      form.load({ name: 'a', note: 'x', lines: [{ amount: '1' }] }, 1);
      await form.submit(); // no field on a page: only the server judges
      expect(form.errorsOf('lines[0].amount')).toHaveLength(1);
      form.set('name', '');
      form.touch('name');
      expect(form.errorsOf('name')).toHaveLength(1);

      form.rebase({ name: 'a', note: 'y', lines: [{ amount: '2' }] }, 2);
      expect(form.values).toEqual({ name: '', note: 'y', lines: [{ amount: '2' }] });
      expect(form.errorsOf('name')).toHaveLength(1);
      expect(form.errorsOf('lines[0].amount')).toHaveLength(0);
      expect(form.version.value).toBe(2);
      expect(form.dirty.value).toBe(true);
      form.set('name', 'a');
      expect(form.dirty.value).toBe(false);
    });

  it('W00.7: a rebase to the current version removes a conflict message; other form messages stay', async () => {
    setUpApp();
    const save = vi.fn().mockRejectedValueOnce(conflict())
      .mockRejectedValueOnce(new ApiError(422, 'RULE', 'Not allowed.'));
    const form = withSetup(() => useForm<Values>({ id: 'f', initial: { name: '' }, save }));
    form.load({ name: 'a' }, 1);
    form.set('name', 'b');
    await form.submit();
    expect(form.message.value?.conflict).toBe(true);
    form.rebase({ name: 'a' }, 2);
    expect(form.message.value).toBeUndefined();
    expect(form.values.name).toBe('b');
    await form.submit();
    expect(form.message.value?.text).toBe('Not allowed.');
    form.rebase({ name: 'a' }, 3);
    expect(form.message.value?.text).toBe('Not allowed.');
  });

  it('W00.7: the reload after a 409 shows the current state, also when a property disappeared', async () => {
    setUpApp();
    const save = vi.fn().mockRejectedValue(conflict());
    const form = withSetup(() => useForm<Values>({ id: 'f', initial: { name: '' }, save,
      reload: () => {
        form.load({ name: 'theirs' }, 5);
        return Promise.resolve();
      } }));
    form.load({ name: 'mine', note: 'old' }, 4);
    form.set('note', 'changed');
    await form.submit();
    expect(form.message.value?.conflict).toBe(true);
    await form.reload();
    expect(form.values).toEqual({ name: 'theirs' });
    expect(form.version.value).toBe(5);
    expect(form.dirty.value).toBe(false);
    expect(form.message.value).toBeUndefined();
  });

  it('W00.7: a second submit while the first one runs sends nothing', async () => {
    setUpApp();
    let release: ((value: unknown) => void) | undefined;
    const save = vi.fn(() => new Promise((resolve) => {
      release = resolve;
    }));
    const form = withSetup(() => useForm<Values>({ id: 'f', initial: { name: 'a' }, save }));
    const first = form.submit();
    const second = await form.submit();
    expect(form.busy.value).toBe(true);
    expect(second).toBeUndefined();
    release?.('saved');
    expect(await first).toBe('saved');
    expect(save).toHaveBeenCalledTimes(1);
    expect(form.busy.value).toBe(false);
  });

  it('W19.5: a field holds input once it is neither what was loaded nor what was proposed; an emptied one does, too', () => {
    setUpApp();
    const form = withSetup(() => useForm<{ lines: { dueDate: string }[] }>({ id: 'f', initial: { lines: [{ dueDate: '' }] }, save: vi.fn() }));
    form.propose('lines[0].dueDate', '2026-12-31');
    expect(form.holdsInput('lines[0].dueDate')).toBe(false);
    form.set('lines[0].dueDate', '');
    expect(form.holdsInput('lines[0].dueDate')).toBe(true);
    form.set('lines[0].dueDate', '2027-01-01');
    form.rows('lines').add({ dueDate: '' });
    form.propose('lines[1].dueDate', '2026-12-31');
    form.rows('lines').move(1, 0);
    expect([form.holdsInput('lines[0].dueDate'), form.holdsInput('lines[1].dueDate')]).toEqual([false, true]); // goes with its row
  });

  it('W19.5: a field the form offers once gets what the server says of every line, the same text once', async () => {
    setUpApp();
    const refusal = (field: string, message: string) => ({ field, code: 'INVALID', message });
    const save = vi.fn().mockRejectedValue(new ApiError(400, ErrorCode.VALIDATION_FAILED, 'Invalid.', [refusal('lines[0].storeId', 'Unknown.'),
      refusal('lines[1].storeId', 'Unknown.'), refusal('lines[1].storeId', 'Closed.'), refusal('lines[1].amount', 'Too much.')]));
    const form = withSetup(() => useForm<{ storeId: string; lines: { amount: string }[] }>({ id: 'f',
      initial: { storeId: '', lines: [{ amount: '1' }, { amount: '2' }] }, save, fieldOf: (field) => field.replace(/^lines\[\d+\]\.(storeId)$/, '$1') }));
    await form.submit();
    expect(form.errorsOf('storeId')).toMatchObject([{ message: 'Unknown.' }, { message: 'Closed.' }]);
    expect(form.errorsOf('lines[1].amount')).toMatchObject([{ message: 'Too much.' }]);
    expect(form.errorsOf('lines[1].storeId')).toEqual([]);
  });
});
