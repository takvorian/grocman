import angleDown from '@openvue/openicons/raw-svg/angle-down.svg?url';
import arrows from '@openvue/openicons/raw-svg/arrow-right-arrow-left.svg?url';
import bars from '@openvue/openicons/raw-svg/bars.svg?url';
import book from '@openvue/openicons/raw-svg/book.svg?url';
import box from '@openvue/openicons/raw-svg/box.svg?url';
import calendar from '@openvue/openicons/raw-svg/calendar.svg?url';
import check from '@openvue/openicons/raw-svg/check.svg?url';
import clipboard from '@openvue/openicons/raw-svg/clipboard.svg?url';
import cog from '@openvue/openicons/raw-svg/cog.svg?url';
import database from '@openvue/openicons/raw-svg/database.svg?url';
import desktop from '@openvue/openicons/raw-svg/desktop.svg?url';
import history from '@openvue/openicons/raw-svg/history.svg?url';
import home from '@openvue/openicons/raw-svg/home.svg?url';
import moon from '@openvue/openicons/raw-svg/moon.svg?url';
import shoppingCart from '@openvue/openicons/raw-svg/shopping-cart.svg?url';
import signOut from '@openvue/openicons/raw-svg/sign-out.svg?url';
import sun from '@openvue/openicons/raw-svg/sun.svg?url';
import times from '@openvue/openicons/raw-svg/times.svg?url';
import user from '@openvue/openicons/raw-svg/user.svg?url';

/**
 * D10, H11: the icons of the application under its own names. Only these SVG files of the icon set are bundled (small
 * ones inline); no icon font and no class of the icon set reaches application code. A new icon is added here.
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
  close: times,
  user,
  expand: angleDown,
  check,
  lightScheme: sun,
  darkScheme: moon,
  systemScheme: desktop,
  signOut,
} as const;

export type IconName = keyof typeof ICONS;
