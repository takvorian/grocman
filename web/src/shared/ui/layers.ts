/**
 * The stacking order above the page (z-index), lowest first. The notices of the application lie below every layer
 * that holds controls of its own, so they never cover one: the navigation drawer, the popups of the UI kit (menus,
 * selects; it numbers them upwards from `popups + 1`) and dialogs, which also leave the notices' strip at the bottom
 * free (`NOTICE_AREA_HEIGHT`), so a notice stays readable and dismissable while a dialog is open.
 */
export const LAYER = {
  notices: 900,
  drawer: 1000,
  popups: 1000,
  dialog: 1050,
} as const;

/**
 * Attribute of an element teleported to the body that a modal leaves usable (not inert): the notices, so that a
 * notice that appears while a dialog is open is announced and can be dismissed. Such an element holds no page content.
 */
export const OUTSIDE_MODALS = 'data-outside-modals';

/** CSS custom property on the root element: the height the notices take at the bottom of the viewport (`0px` without). */
export const NOTICE_AREA_HEIGHT = '--app-notice-area-height';
