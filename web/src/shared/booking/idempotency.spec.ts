import { describe, expect, it, vi } from 'vitest';
import { ApiError } from '@/api';
import { createBookingSender, newIdempotencyKey, type IdempotencyHeaders } from './idempotency';

const failure = (status: number, code: string): ApiError => new ApiError(status, code, code);
const LOST = failure(0, 'NETWORK');
const CONFLICT = failure(409, 'CONCURRENT_MODIFICATION');
const REFUSED = failure(422, 'INSUFFICIENT_STOCK');

/** Sends with the given outcomes, one after the other (`undefined`: booked), and notes body and key of each request. */
function sending(...outcomes: (ApiError | undefined)[]) {
  const requests: { body: string; key: string }[] = [];
  const lost = vi.fn();
  let built = 0;
  const sender = createBookingSender<string, string>({ lost, post: (body, headers: IdempotencyHeaders) => {
    requests.push({ body, key: headers['Idempotency-Key'] });
    const outcome = outcomes.shift();
    return outcome === undefined ? Promise.resolve('booked') : Promise.reject(outcome);
  } });
  const send = (input: string) => sender.send(input, () => `${input} ${(built += 1)}`).catch((error: unknown) => error);
  const keys = (): string[] => requests.map(({ key }) => key);
  return { sender, send, requests, keys, lost };
}

describe('sending a booking once (FM-BK-6, D54)', () => {
  it('FM-BK-6: keys are random UUIDs, also without a secure context', () => {
    vi.stubGlobal('crypto', { getRandomValues: crypto.getRandomValues.bind(crypto) });
    const keys = Array.from({ length: 50 }, newIdempotencyKey);
    vi.unstubAllGlobals();
    keys.forEach((key) => expect(key).toMatch(/^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/));
    expect(new Set(keys).size).toBe(50);
  });

  it.each([LOST, failure(0, 'TIMEOUT'), failure(502, 'UNEXPECTED_RESPONSE')])(
    'FM-BK-6: after a lost answer ($code) the same input repeats the same request', async (error) => {
      const { sender, send, requests, lost } = sending(error);
      expect(await send('milk')).toBe(error);
      expect(lost).toHaveBeenCalledExactlyOnceWith(error);
      expect(sender.isRepeat('milk')).toBe(true);
      expect(await send('milk')).toBe('booked');
      expect(requests[1]).toEqual(requests[0]); // the body as well: it is not built again
      expect(sender.isRepeat('milk')).toBe(false);
    });

  it('FM-BK-6: another input is another booking; going back to the first repeats the first', async () => {
    const { send, requests } = sending(LOST, LOST);
    await send('milk');
    await send('flour');
    await send('milk');
    expect(requests[1]?.key).not.toBe(requests[0]?.key);
    expect(requests[2]).toEqual(requests[0]);
  });

  it('FM-BK-6: the same input after a booking or a refusal is a new request', async () => {
    const { send, keys, lost } = sending(undefined, REFUSED);
    await send('milk');
    await send('milk');
    await send('milk');
    expect(new Set(keys()).size).toBe(3);
    expect(lost).not.toHaveBeenCalled();
  });

  it('D54: a conflict of a repetition keeps the key, because the first request may still run; a refusal ends it', async () => {
    const { send, keys } = sending(LOST, CONFLICT, REFUSED);
    await send('milk');
    await send('milk');
    await send('milk');
    await send('milk');
    const [first, second, third, fourth] = keys();
    expect([second, third]).toEqual([first, first]);
    expect(fourth).not.toBe(first);
  });

  it.each([[401, 'UNAUTHENTICATED'], [403, 'FORBIDDEN'], [403, 'CSRF_TOKEN_INVALID'], [429, 'TOO_MANY_ATTEMPTS'], [503, 'UNEXPECTED_RESPONSE'],
    [404, 'UNEXPECTED_RESPONSE'], [0, 'NETWORK'], [409, 'CONCURRENT_MODIFICATION']])(
    'FM-BK-6: %i %s says nothing about a request without an answer: its key is kept', async (status, code) => {
      const { send, requests } = sending(LOST, failure(status, code));
      await send('milk');
      await send('milk');
      expect(await send('milk')).toBe('booked');
      expect(requests[2]).toEqual(requests[0]);
    });

  it.each([[400, 'VALIDATION_FAILED'], [404, 'NOT_FOUND'], [409, 'ALREADY_REVERSED'], [422, 'STOCK_ENTRY_CLOSED']])(
    'FM-BK-6: %i %s of a repetition proves that the first request was not booked: the next one is new', async (status, code) => {
      const { send, keys } = sending(LOST, failure(status, code));
      await send('milk');
      await send('milk');
      await send('milk');
      const [first, second, third] = keys();
      expect(second).toBe(first);
      expect(third).not.toBe(first);
    });

  it('D72, FM-BK-6: a conflict that names the version of an entry is an answer of the booking: the next one is new', async () => {
    const stale = new ApiError(409, 'CONCURRENT_MODIFICATION', '', [{ field: 'lines[0].version', code: 'CONCURRENT_MODIFICATION', message: '' }]);
    const { send, keys } = sending(LOST, stale);
    await send('milk');
    await send('milk');
    await send('milk');
    const [first, second, third] = keys();
    expect(second).toBe(first);
    expect(third).not.toBe(first);
  });

  it('FM-BK-6: what is refused at once leaves no key, whatever the answer', async () => {
    const { sender, send } = sending(failure(403, 'FORBIDDEN'));
    await send('milk');
    expect(sender.isRepeat('milk')).toBe(false);
  });

  it('FM-BK-6: what the user has given up is not repeated: the same input is another booking', async () => {
    const { sender, send, keys } = sending(LOST, LOST);
    await send('milk');
    await send('flour');
    sender.forget();
    expect([sender.isRepeat('milk'), sender.isRepeat('flour')]).toEqual([false, false]);
    await send('milk');
    expect(new Set(keys()).size).toBe(3);
  });

  it('FM-BK-6: giving up is final: a request that is still running then is not repeated either, whatever becomes of it', async () => {
    const requests: string[] = [];
    let fail: (error: ApiError) => void = () => undefined;
    const lost = vi.fn();
    const sender = createBookingSender<string, string>({ lost, post: (_body, headers) => new Promise((_resolve, reject) => {
      requests.push(headers['Idempotency-Key']);
      fail = reject;
    }) });
    const answerLost = async (between: () => void): Promise<void> => {
      const running = sender.send('milk', () => 'milk').catch(() => undefined);
      await Promise.resolve();
      between();
      fail(LOST);
      await running;
    };
    await answerLost(() => sender.forget());
    expect(sender.isRepeat('milk')).toBe(false);
    expect(lost).toHaveBeenCalledTimes(1);
    await answerLost(() => undefined);
    expect(sender.isRepeat('milk')).toBe(true); // of the request after it, which was not given up
    expect(new Set(requests).size).toBe(2);
    await answerLost(() => sender.forget());
    expect(sender.isRepeat('milk')).toBe(false);
  });

  it('FM-BK-6: nothing is kept when the request could not be made', async () => {
    const { sender } = sending();
    await expect(sender.send('milk', () => Promise.reject(LOST))).rejects.toBe(LOST);
    expect(sender.isRepeat('milk')).toBe(false);
  });
});
