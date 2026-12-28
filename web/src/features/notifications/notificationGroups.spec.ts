import { describe, expect, it } from 'vitest';
import { NOTIFICATION_GROUPS } from './notificationGroups';
import { SETTING_TEXTS } from './settingTexts';

describe('groups of the notification settings (W23.2, FM-SET)', () => {
  it('W23.2: every notification setting is in exactly one group, in the order of the page', () => {
    expect(Object.values(NOTIFICATION_GROUPS).flat()).toEqual(Object.keys(SETTING_TEXTS));
  });
});
