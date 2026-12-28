import angleDoubleLeft from '@openvue/openicons/raw-svg/angle-double-left.svg?url&no-inline';
import angleDoubleRight from '@openvue/openicons/raw-svg/angle-double-right.svg?url&no-inline';
import angleDown from '@openvue/openicons/raw-svg/angle-down.svg?url';
import angleLeft from '@openvue/openicons/raw-svg/angle-left.svg?url&no-inline';
import angleRight from '@openvue/openicons/raw-svg/angle-right.svg?url&no-inline';
import arrowDown from '@openvue/openicons/raw-svg/arrow-down.svg?url&no-inline';
import arrows from '@openvue/openicons/raw-svg/arrow-right-arrow-left.svg?url';
import arrowUp from '@openvue/openicons/raw-svg/arrow-up.svg?url&no-inline';
import bars from '@openvue/openicons/raw-svg/bars.svg?url';
import bell from '@openvue/openicons/raw-svg/bell.svg?url';
import book from '@openvue/openicons/raw-svg/book.svg?url';
import box from '@openvue/openicons/raw-svg/box.svg?url';
import calendar from '@openvue/openicons/raw-svg/calendar.svg?url';
import check from '@openvue/openicons/raw-svg/check.svg?url';
import clipboard from '@openvue/openicons/raw-svg/clipboard.svg?url';
import cog from '@openvue/openicons/raw-svg/cog.svg?url';
import database from '@openvue/openicons/raw-svg/database.svg?url';
import desktop from '@openvue/openicons/raw-svg/desktop.svg?url';
import download from '@openvue/openicons/raw-svg/download.svg?url&no-inline';
import drop from '@openvue/openicons/raw-svg/drop.svg?url&no-inline';
import ellipsis from '@openvue/openicons/raw-svg/ellipsis-v.svg?url&no-inline';
import filterSlash from '@openvue/openicons/raw-svg/filter-slash.svg?url&no-inline';
import history from '@openvue/openicons/raw-svg/history.svg?url';
import home from '@openvue/openicons/raw-svg/home.svg?url';
import language from '@openvue/openicons/raw-svg/language.svg?url&no-inline';
import moon from '@openvue/openicons/raw-svg/moon.svg?url';
import pencil from '@openvue/openicons/raw-svg/pencil.svg?url&no-inline';
import plus from '@openvue/openicons/raw-svg/plus.svg?url&no-inline';
import refresh from '@openvue/openicons/raw-svg/refresh.svg?url&no-inline';
import shoppingCart from '@openvue/openicons/raw-svg/shopping-cart.svg?url';
import signOut from '@openvue/openicons/raw-svg/sign-out.svg?url';
import snowflake from '@openvue/openicons/raw-svg/snowflake.svg?url&no-inline';
import sortAlt from '@openvue/openicons/raw-svg/sort-alt.svg?url&no-inline';
import sortDown from '@openvue/openicons/raw-svg/sort-amount-down.svg?url&no-inline';
import sortUp from '@openvue/openicons/raw-svg/sort-amount-up-alt.svg?url&no-inline';
import starFill from '@openvue/openicons/raw-svg/star-fill.svg?url&no-inline';
import sun from '@openvue/openicons/raw-svg/sun.svg?url';
import table from '@openvue/openicons/raw-svg/table.svg?url&no-inline';
import times from '@openvue/openicons/raw-svg/times.svg?url';
import trash from '@openvue/openicons/raw-svg/trash.svg?url&no-inline';
import undo from '@openvue/openicons/raw-svg/undo.svg?url&no-inline';
import upload from '@openvue/openicons/raw-svg/upload.svg?url&no-inline';
import user from '@openvue/openicons/raw-svg/user.svg?url';
import actionBake from './icons/action-bake.svg?url&no-inline';
import actionBlanch from './icons/action-blanch.svg?url&no-inline';
import actionCook from './icons/action-cook.svg?url&no-inline';
import actionCut from './icons/action-cut.svg?url&no-inline';
import actionFerment from './icons/action-ferment.svg?url&no-inline';
import actionFry from './icons/action-fry.svg?url&no-inline';
import actionGrate from './icons/action-grate.svg?url&no-inline';
import actionGrill from './icons/action-grill.svg?url&no-inline';
import actionMarinate from './icons/action-marinate.svg?url&no-inline';
import actionMix from './icons/action-mix.svg?url&no-inline';
import actionOpen from './icons/action-open.svg?url&no-inline';
import actionOther from './icons/action-other.svg?url&no-inline';
import actionPeel from './icons/action-peel.svg?url&no-inline';
import actionPickle from './icons/action-pickle.svg?url&no-inline';
import actionPortion from './icons/action-portion.svg?url&no-inline';
import actionSteam from './icons/action-steam.svg?url&no-inline';
import actionThaw from './icons/action-thaw.svg?url&no-inline';
import bookingConsumption from './icons/booking-consumption.svg?url&no-inline';
import bookingContainer from './icons/booking-container.svg?url&no-inline';
import bookingMerge from './icons/booking-merge.svg?url&no-inline';
import bookingNote from './icons/booking-note.svg?url&no-inline';
import bookingPurchase from './icons/booking-purchase.svg?url&no-inline';
import bookingSplit from './icons/booking-split.svg?url&no-inline';
import bookingStateChange from './icons/booking-state-change.svg?url&no-inline';
import calculator from '@openvue/openicons/raw-svg/calculator.svg?url&no-inline';
import camera from './icons/camera.svg?url&no-inline';

/**
 * D10, H11: the icons of the application under its own names. Only these SVG files of the icon set are bundled (small
 * ones inline); no icon font and no class of the icon set reaches application code. A new icon is added here.
 * Icons of the shell are inlined into the main chunk; icons only list and edit pages show (`?url&no-inline`) stay
 * separate files, so they cost the start nothing and are loaded (and cached) with the first such page.
 * The symbols of the actions (W09.1) and bookings (W00.9) the icon set lacks and the camera of the scan (W04.4) are
 * drawn for GrocMan (`icons/*.svg`: 24 × 24, lines of 1.5).
 */
export const ICONS = {
  home,
  stock: box,
  bookings: arrows,
  shopping: shoppingCart,
  inventory: clipboard,
  recipes: book,
  mealPlan: calendar,
  journal: history,
  masterData: database,
  settings: cog,
  menu: bars,
  more: ellipsis,
  close: times,
  user,
  notifications: bell,
  expand: angleDown,
  check,
  lightScheme: sun,
  darkScheme: moon,
  systemScheme: desktop,
  signOut,
  add: plus,
  edit: pencil,
  delete: trash,
  reload: refresh,
  download,
  upload,
  undo,
  languages: language,
  columns: table,
  resetFilters: filterSlash,
  sortable: sortAlt,
  sortAscending: sortUp,
  sortDescending: sortDown,
  firstPage: angleDoubleLeft,
  previousPage: angleLeft,
  nextPage: angleRight,
  lastPage: angleDoubleRight,
  dragHandle: bars,
  moveUp: arrowUp,
  moveDown: arrowDown,
  defaultChoice: starFill,
  camera,
  actionCook,
  actionBake,
  actionFry,
  actionGrill,
  actionSteam,
  actionBlanch,
  actionFreeze: snowflake,
  actionThaw,
  actionSoak: drop,
  actionCut,
  actionPeel,
  actionGrate,
  actionMix,
  actionPortion,
  actionMarinate,
  actionPickle,
  actionFerment,
  actionDry: sun,
  actionOpen,
  actionOther,
  bookingPurchase,
  bookingConsumption,
  bookingOpening: actionOpen,
  bookingSpoilage: trash,
  bookingTransfer: arrows,
  bookingStateChange,
  bookingSplit,
  bookingMerge,
  bookingAmount: calculator,
  bookingDueDate: calendar,
  bookingChillFrom: snowflake,
  bookingContainer,
  bookingNote,
} as const;

export type IconName = keyof typeof ICONS;
