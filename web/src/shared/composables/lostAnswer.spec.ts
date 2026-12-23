import { describe, expect, it, vi } from 'vitest';
import { ApiError } from '@/api';
import { settle } from '@/test/app';
import { reportRejectionsToWindow } from '@/test/rejections';
import { readAgainAfterLostAnswer } from './lostAnswer';

describe('reading again after a lost answer (W00.7)', () => {
  it('W00.7: a request the page cancelled itself is no lost answer: nothing is read again', () => {
    const refresh = vi.fn();
    readAgainAfterLostAnswer(ApiError.aborted(), refresh);
    expect(refresh).not.toHaveBeenCalled();
  });

  it('W00.7: a server that cannot be read either is not said again, but a defect of the reading is thrown on', async () => {
    reportRejectionsToWindow();
    const reported = vi.fn((event: Event) => event.preventDefault());
    window.addEventListener('unhandledrejection', reported);
    try {
      readAgainAfterLostAnswer(ApiError.network(), () => Promise.reject(ApiError.network()));
      await settle();
      expect(reported).not.toHaveBeenCalled();
      const defect = new Error('a defect');
      readAgainAfterLostAnswer(ApiError.network(), () => Promise.reject(defect));
      await vi.waitFor(() => expect(reported).toHaveBeenCalledTimes(1));
      expect(reported.mock.calls[0]?.[0]).toMatchObject({ reason: defect });
    } finally {
      window.removeEventListener('unhandledrejection', reported);
    }
  });
});
