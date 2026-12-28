import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import type { Permission } from '@/api';
import { h } from 'vue';
import { defineFeature, type Feature } from '@/app/features/feature';
import { FEATURES } from '@/app/features/registry';
import { renderApp } from '@/test/app';
import { bookingHousehold, installBookingServer } from '@/test/booking/bookingServer';
import { onPage } from '@/test/events';
import { withPermissions, type FakeServer } from '@/test/fakeServer';
import { household as labelsHousehold, installLabelsServer } from '@/test/labels/labelsServer';
import { plain } from '@/test/pageActions';
import { completeProducts } from '@/test/products/productsServer';
import { household as statesHousehold, installStatesServer } from '@/test/states/statesServer';
import { installStockServer, stockHousehold } from '@/test/stock/stockServer';
import { installStockListsServer } from '@/test/stock/stockListsServer';
import { installNotificationServer, notificationState, run, type NotificationState } from './notificationsServer';

/** Test support only: bell and start page in the whole application, with a stock that has something to report. */
export const HOLDER: Permission[] = ['STOCK_READ', 'STOCK_BOOK', 'STOCK_REVERSE', 'MASTERDATA_READ'];

/** A page that asks the server for nothing: the bell alone. */
export const QUIET = '/quiet';
const quiet = defineFeature({ name: 'quiet', routes: [{ path: 'quiet', component: () => Promise.resolve({ render: () => h('h1', 'Quiet') }) }] });

/** What is read of an element, its parts divided by a space. */
export function readText(element: Element): string {
  const walker = document.createTreeWalker(element, NodeFilter.SHOW_TEXT);
  const texts: string[] = [];
  while (walker.nextNode() !== null) {
    texts.push(plain(walker.currentNode.textContent));
  }
  return texts.filter((text) => text !== '').join(' ');
}

export interface NotificationPageOptions {
  path?: string;
  permissions?: Permission[];
  german?: boolean;
  features?: readonly Feature[];
  /** Changes the stock before the first run of the server. */
  stock?: (state: NotificationState) => void;
  arrange?: (state: NotificationState, server: FakeServer) => void;
}

export async function renderNotified(options: NotificationPageOptions = {}) {
  const { path = '/', permissions = HOLDER, german = false, features = FEATURES } = options;
  const state = notificationState(bookingHousehold(stockHousehold()));
  options.stock?.(state);
  run(state);
  const signedIn = withPermissions(...permissions);
  const app = await renderApp(path, {
    user: german ? { ...signedIn, language: 'de' } : signedIn, ...(german ? { storedLanguage: 'de' } : {}),
    features: [...features, quiet],
    before: (server) => {
      const labels = labelsHousehold();
      labels.products.products.push(completeProducts()[0]);
      installLabelsServer(server, labels);
      installStatesServer(server, statesHousehold());
      installStockServer(server, state.booking.stock);
      installBookingServer(server, state.booking);
      installStockListsServer(server, state.booking);
      installNotificationServer(server, state);
      options.arrange?.(state, server);
    },
  });
  return { ...app, state, user: userEvent.setup({ delay: null }) };
}

const BELL = /^(Notifications|Benachrichtigungen), /;

/** The bell, once its number is known; without `unread` whatever it says. */
export const bell = (unread?: number): Promise<HTMLElement> => onPage(() => screen.queryByRole('button', {
  name: unread === undefined ? BELL : unread === 0 ? /none unread|keine ungelesen/ : new RegExp(`, ${unread} (unread|ungelesen)$`) }));

/** The open panel of the bell. */
export const panel = (): Promise<HTMLElement> => onPage(() => document.querySelector<HTMLElement>('#notifications-panel'));

/** The notifications on the start page. */
export const homeList = (): Promise<HTMLElement> => onPage(() => document.querySelector<HTMLElement>('#home-notifications li')
  ?.closest<HTMLElement>('#home-notifications') ?? null);

/** The notifications in a place, as read. */
export const itemsOf = (place: HTMLElement): string[] => within(place).queryAllByRole('listitem')
  .map(readText);

/** The notification of this name and type. */
export function itemOf(place: HTMLElement, ...parts: string[]): HTMLElement {
  const found = within(place).queryAllByRole('listitem').find((item) => parts.every((part) => readText(item).includes(part)));
  if (found === undefined) {
    throw new Error(`no notification with ${parts.join(', ')}: ${itemsOf(place).join(' | ')}`);
  }
  return found;
}

/** What the live region of the bell says, or nothing. */
export const announced = (): string => plain(document.querySelector('.notification-bell [aria-live]')?.textContent);
