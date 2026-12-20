import { describe, expect, it } from 'vitest';
import { allDynamicKeys, enumKey } from './dynamicKeys';

describe('dynamic text keys (Q-I18N-8, CLAUDE.md: common.enum.<EnumName>.<VALUE>)', () => {
  it('builds enum keys', () => {
    expect(enumKey('Permission', 'STOCK_READ')).toBe('common.enum.Permission.STOCK_READ');
  });

  it('lists every key of every declared enum', () => {
    expect(allDynamicKeys()).toContain('common.enum.Permission.USER_ADMIN');
    expect(allDynamicKeys()).toContain('common.enum.BookingType.PRODUCE');
    expect(allDynamicKeys()).toContain('common.enum.KeyUsage.PRODUCT');
    // 17 permissions, 11 booking types, 2 key usages
    expect(allDynamicKeys()).toHaveLength(30);
  });
});
