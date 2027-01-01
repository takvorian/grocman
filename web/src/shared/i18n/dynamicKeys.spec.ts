import { describe, expect, it } from 'vitest';
import { allDynamicKeys, enumKey } from './dynamicKeys';

describe('dynamic text keys (Q-I18N-8, CLAUDE.md: common.enum.<EnumName>.<VALUE>)', () => {
  it('builds enum keys', () => {
    expect(enumKey('Permission', 'STOCK_READ')).toBe('common.enum.Permission.STOCK_READ');
  });

  it('lists every key of every declared enum', () => {
    expect(allDynamicKeys()).toContain('common.enum.Permission.USER_ADMIN');
    expect(allDynamicKeys()).toContain('common.enum.DayOfWeek.SATURDAY');
    expect(allDynamicKeys()).toContain('common.enum.ColorScheme.SYSTEM');
    expect(allDynamicKeys()).toContain('common.enum.PermissionArea.USER');
    expect(allDynamicKeys()).toContain('common.enum.PermissionKind.ADMIN');
    expect(allDynamicKeys()).toContain('common.enum.TextStatus.MISSING');
    expect(allDynamicKeys()).toContain('common.enum.BookingType.PRODUCE');
    expect(allDynamicKeys()).toContain('common.enum.BookingSource.SYSTEM');
    expect(allDynamicKeys()).toContain('common.enum.BookingReferenceType.STOCKTAKING');
    expect(allDynamicKeys()).toContain('common.enum.KeyUsage.PRODUCT');
    expect(allDynamicKeys()).toContain('common.enum.UnitKind.KITCHEN');
    expect(allDynamicKeys()).toContain('common.enum.ConversionScope.BARCODE');
    expect(allDynamicKeys()).toContain('common.enum.LocationType.FREEZER');
    expect(allDynamicKeys()).toContain('common.enum.ActionIcon.MARINATE');
    expect(allDynamicKeys()).toContain('common.enum.ProductKind.DISH');
    expect(allDynamicKeys()).toContain('common.enum.DueType.USE_BY');
    expect(allDynamicKeys()).toContain('common.enum.ChillMode.DAYS_BEFORE_DUE');
    expect(allDynamicKeys()).toContain('common.enum.NutritionWarning.SUM_EXCEEDS_REFERENCE');
    expect(allDynamicKeys()).toContain('common.enum.ResolutionLevel.PARENT_PRODUCT');
    expect(allDynamicKeys()).toContain('common.enum.LookupFailure.TIMEOUT');
    expect(allDynamicKeys()).toContain('common.enum.LabelLayout.TEXT_BESIDE');
    expect(allDynamicKeys()).toContain('common.enum.PriceSource.MANUAL');
    expect(allDynamicKeys()).toContain('common.enum.PriceHistoryPeriod.ALL');
    expect(allDynamicKeys()).toContain('common.enum.TransitionDueMode.EARLIEST');
    expect(allDynamicKeys()).toContain('common.enum.LookupPart.PICTURE');
    expect(allDynamicKeys()).toContain('common.enum.MergeDueDateRule.LATEST');
    expect(allDynamicKeys()).toContain('common.enum.NotificationType.UNMAPPED_INGREDIENTS');
    expect(allDynamicKeys()).toContain('common.enum.NotificationChannel.EMAIL');
    expect(allDynamicKeys()).toContain('common.enum.SmtpSecurity.STARTTLS');
    expect(allDynamicKeys()).toContain('common.enum.StockStatus.OUT_OF_STOCK');
    expect(allDynamicKeys()).toContain('common.enum.MailObstacle.NOT_A_RECIPIENT');
    expect(allDynamicKeys()).toHaveLength(
      17 + 7 + 3 + 10 + 5 + 3 + 11 + 2 + 6 + 3 + 3 + 20 + 2 + 2 + 3 + 3 + 4 + 15 + 4 + 10 + 2 + 2 + 4 + 3 + 3 + 2 +
        (5 + 3 + 3) + 2 + 6 + 5 + 4 + 7 + (3 + 2 + 10 + 3 + 5 + 6 + 5 + 2),
    );
  });
});
