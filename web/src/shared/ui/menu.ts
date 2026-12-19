import type { IconName } from './icons';

/** An entry of a menu that does something when chosen. */
export interface MenuAction {
  kind: 'action';
  id: string;
  label: string;
  icon?: IconName;
  /** Marks the current one of several alternatives (shown with a check mark). */
  checked?: boolean;
  select(): void;
}

/** A heading with actions below it. */
export interface MenuGroup {
  kind: 'group';
  id: string;
  label: string;
  actions: readonly MenuAction[];
}

export interface MenuSeparator {
  kind: 'separator';
  id: string;
}

export type MenuEntry = MenuAction | MenuGroup | MenuSeparator;
