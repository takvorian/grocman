/**
 * The stacking order above the page (z-index), lowest first. Every layer above the page takes its number from here;
 * inside the page only small local numbers (below `PAGE_LAYER_LIMIT`, for sticky table cells and the like) are used.
 *
 * - `drawer`, `dialog`: modal layers. Their mask dims the whole viewport; their panel keeps clear of the notices'
 *   strip at the bottom (`NOTICE_AREA_HEIGHT`).
 * - `notices`: above the masks, so a notice stays readable and dismissable while a modal is open, and it can cover
 *   no control of a modal (its panel ends above the strip) nor of the header (at the top) or the page (whose end
 *   can be scrolled above the strip).
 * - `popups`: everything the user opens and uses in place – menus, selects and other overlays of the UI kit (it
 *   numbers them upwards from `popups + 1`) and the application's own panels (column chooser, multi-choice filter).
 *   They lie above everything else, also above a dialog that holds them and above the notices. A popup belongs to what
 *   opened it; nothing opens a modal from a popup that stays open (a menu closes before its action runs).
 */
export const LAYER = {
  drawer: 1000,
  dialog: 1050,
  notices: 1080,
  popups: 1100,
} as const;

/** Local z-index numbers inside the page (sticky cells, a carried list item, the skip link) stay below this. */
export const PAGE_LAYER_LIMIT = 100;

/**
 * Attribute of an element teleported to the body that a modal leaves usable (not inert): the notices, so that a
 * notice that appears while a dialog is open is announced and can be dismissed. Such an element holds no page content.
 */
export const OUTSIDE_MODALS = 'data-outside-modals';

/**
 * Class of the action buttons of a form inside a dialog's content (`FormActions` and the like): in a `UiDialog` they
 * stay visible at the bottom while the content scrolls, like the `footer` slot.
 */
export const DIALOG_ACTIONS_CLASS = 'ui-dialog-actions';

/** CSS custom property on the root element: the height the notices take at the bottom of the viewport (`0px` without). */
export const NOTICE_AREA_HEIGHT = '--app-notice-area-height';
