import { render, screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { defineComponent, h, nextTick, ref } from 'vue';
import { describe, expect, it, vi } from 'vitest';
import { appI18n, textKey } from '@/shared/i18n';
import { installUiKit, LAYER, OUTSIDE_MODALS, UiDialog } from '@/shared/ui';
import { settle } from '@/test/app';
import { removed } from '@/test/events';
import { plain, type User } from '@/test/pageActions';
import { simulateKeys } from '@/test/products/scannerKeys';
import { type FakeCamera, type FakeCameraOptions, installFakeCamera, patiently } from '@/test/scan/fakeCamera';
import { shippedTexts } from '@/test/shippedTexts';
import { anyCode, CameraScan, usePlaceScanner, type CodeCheck } from '.';
import CameraScanDialog from './CameraScanDialog.vue';
import * as libraryDecoder from './libraryDecoder';
import { PICTURE_LIMIT_MS } from './useCameraScan';

const MILK = '4001234567893';
const JUICE = '4012345678901';
const ADDRESS = 'https://maker.example.org/product';
const keys = simulateKeys();

const plugins = [appI18n, { install: installUiKit }];
function renderScan(check: CodeCheck = anyCode) {
  appI18n.global.setLocaleMessage('en', Object.fromEntries(shippedTexts('en')));
  const read = vi.fn<(code: string) => void>();
  const view = render(CameraScan, { props: { check, onRead: read }, global: { plugins } });
  return { ...view, read, user: userEvent.setup({ delay: null }) };
}
const openButton = () => screen.getByRole('button', { name: 'Scan with camera' });
const dialog = () => screen.getByRole('dialog', { name: 'Scan with the camera' });
const inDialog = () => within(dialog());
const cancel = () => inDialog().getByRole('button', { name: 'Cancel' });
const again = () => inDialog().queryByRole('button', { name: 'Try again' });

async function open(options: FakeCameraOptions = {}, arrange: (camera: FakeCamera) => void = () => undefined,
  check: CodeCheck = anyCode) {
  const camera = installFakeCamera(options);
  arrange(camera);
  const app = renderScan(check);
  await app.user.click(openButton());
  await settle();
  return { ...app, camera };
}
const live = () => patiently(() => expect(inDialog().getByRole('status')).toHaveTextContent(/^Hold the code/));
const readTimes = (camera: FakeCamera, count: number) =>
  patiently(() => expect(camera.detect.mock.calls.length).toBeGreaterThanOrEqual(count));

async function expectClosed(user: User, camera: FakeCamera): Promise<void> {
  expect(user).toBeDefined();
  expect(screen.queryByRole('dialog')).toBeNull();
  expect(camera.isOff()).toBe(true);
  await patiently(() => expect(openButton()).toHaveFocus());
}

describe('reading a code with the camera (W04.4, FM-QR-2)', () => {
  it('W04.4: a code read twice is handed over once; the camera is off, the focus back, and it is announced', async () => {
    const { user, read, camera } = await open();
    const element = dialog();
    let atHandover: unknown;
    read.mockImplementation(() => {
      atHandover = { off: camera.isOff(), dialog: screen.queryByRole('dialog'), focused: document.activeElement === openButton() };
    });
    const before = camera.detect.mock.calls.length;
    camera.sees([MILK]);
    await removed(element);
    await settle();
    expect(read.mock.calls).toEqual([[MILK]]);
    expect(atHandover).toEqual({ off: true, dialog: null, focused: true });
    await expectClosed(user, camera);
    await patiently(() => expect(screen.getByRole('status')).toHaveTextContent(`Code read: ${MILK}`));
    expect(camera.detect.mock.calls.length - before).toBeLessThanOrEqual(3); // one of them may have begun before
  });

  it.each([
    ['a browser that announces every picture', true], ['an older browser', false],
  ])('W04.4: a camera that stalls never confirms its last picture: %s', async (_what, announcesFrames) => {
    const { read, camera } = await open({ announcesFrames }, (device) => {
      device.stallsAfter(1);
      device.sees([MILK]);
    });
    await readTimes(camera, 1);
    await new Promise((resolve) => setTimeout(resolve, 900));
    expect(camera.detect).toHaveBeenCalledTimes(1);
    expect(read).not.toHaveBeenCalled();
    camera.stallsAfter(Infinity);
    await patiently(() => expect(read).toHaveBeenCalledWith(MILK));
    expect(camera.detect).toHaveBeenCalledTimes(2);
  });

  it('W04.4: one reading is not enough, nor are two with another code or none between them', async () => {
    const { read, camera } = await open({}, (device) => device.sees([MILK], [JUICE], [MILK], [], [MILK], []));
    await readTimes(camera, 7);
    expect(read).not.toHaveBeenCalled();
    camera.sees([JUICE]);
    await patiently(() => expect(read).toHaveBeenCalledWith(JUICE));
  });

  it('W04.4: readings leave the device time: at least 200 ms between two, twice as long as a slow one took', async () => {
    const { camera } = await open();
    await readTimes(camera, 1);
    const [first] = camera.detect.mock.invocationCallOrder;
    expect(first).toBeDefined();
    let last = performance.now();
    const pauses: number[] = [];
    camera.detect.mockImplementation(async () => {
      pauses.push(performance.now() - last);
      await new Promise((resolve) => setTimeout(resolve, 150));
      last = performance.now();
      return [];
    });
    const before = camera.detect.mock.calls.length;
    await readTimes(camera, before + 3);
    expect(Math.min(...pauses.slice(1))).toBeGreaterThanOrEqual(290);
    camera.detect.mockImplementation(() => {
      pauses.push(performance.now() - last);
      last = performance.now();
      return Promise.resolve([]);
    });
    await readTimes(camera, before + 4);
    pauses.length = 0;
    await readTimes(camera, before + 7);
    expect(Math.min(...pauses)).toBeGreaterThanOrEqual(190);
  });

  it('FM-QR-2: a code that is none here is said with its reason, and the camera goes on', async () => {
    const { read, camera } = await open({}, (device) => device.sees([ADDRESS]));
    await inDialog().findByText(`Read, but not used: ${ADDRESS}. This is neither a barcode nor the code of a label.`);
    expect(read).not.toHaveBeenCalled();
    expect(camera.isOff()).toBe(false);
    camera.sees(['grocman:p:7']);
    await patiently(() => expect(read).toHaveBeenCalledWith('grocman:p:7'));
  });

  it('W04.4, FM-QR-2: a refused code the camera goes on seeing is said once; another one is said', async () => {
    const { camera } = await open({}, (device) => device.sees([ADDRESS]));
    const before = await inDialog().findByText(/^Read, but not used/);
    await readTimes(camera, camera.detect.mock.calls.length + 4);
    expect(inDialog().getByText(/^Read, but not used/)).toBe(before); // drawn anew it would be read out again
    camera.sees([`${ADDRESS}/2`]);
    await patiently(() => expect(inDialog().getByText(/^Read, but not used/)).toHaveTextContent(`${ADDRESS}/2`));
    expect(before).not.toBeInTheDocument();
  });

  it('W04.4: a code that was refused is no longer named once the camera starts anew', async () => {
    const { camera } = await open({}, (device) => device.sees([ADDRESS]));
    await inDialog().findByText(/^Read, but not used/);
    camera.sees([]);
    camera.hideTab(true);
    camera.hideTab(false);
    await live();
    expect(inDialog().queryByText(/^Read, but not used/)).toBeNull();
  });

  it('FM-QR-2: of two codes in the picture the one that counts wins; a long address is shortened', async () => {
    const { read, camera } = await open({}, (device) => device.sees([`https://${'a'.repeat(80)}`]));
    await inDialog().findByText(`Read, but not used: https://${'a'.repeat(56)}…. This is neither a barcode nor the code of a label.`);
    camera.sees([ADDRESS, MILK]);
    await patiently(() => expect(read).toHaveBeenCalledWith(MILK));
  });

  it('W04.4: a code of nothing but white space is none', async () => {
    const { read, camera } = await open({}, (device) => device.sees([' \n']), () => undefined);
    await readTimes(camera, 3);
    expect(read).not.toHaveBeenCalled();
  });

  /** A page behind the dialog that takes scans, too. */
  function renderPlaceBehind() {
    const behind = vi.fn();
    render(defineComponent({ setup() {
      const root = ref<HTMLElement | null>(null);
      usePlaceScanner({ place: () => root.value, belowQuestions: true, isBlocked: () => false, before: () => undefined, scanned: behind, keyInPlace: behind });
      return () => h('main', { ref: root }, 'Page');
    } }));
    return behind;
  }

  it('W04.4: a hand scanner used in the open dialog does the same as the camera and presses nothing', async () => {
    const { user, read, camera } = await open();
    await live();
    const behind = renderPlaceBehind();
    cancel().focus();
    keys.likeScanner();
    await user.keyboard(`${ADDRESS}{Enter}`);
    expect(dialog()).toBeInTheDocument();
    expect(inDialog().getByText(/^Read, but not used/)).toBeInTheDocument();
    keys.likeScanner();
    await user.keyboard(`${MILK}{Enter}`);
    expect(behind).not.toHaveBeenCalled(); // neither its scans nor its keys
    await settle();
    expect(read.mock.calls).toEqual([[MILK]]);
    await expectClosed(user, camera);
  });

  it('W04.4, D88: a scan that is refused is said again when it comes again, also typed into the choice of the camera, which stays', async () => {
    const { user, read } = await open({ cameras: ['Back', 'Front'] });
    await live();
    const choice = inDialog().getByRole<HTMLSelectElement>('combobox', { name: 'Camera' });
    const [chosen, other] = [...choice.options].map(({ value }) => value);
    expect(choice).toHaveValue(chosen);
    choice.addEventListener('keydown', () => { // browsers choose the entry that begins with what is typed
      choice.value = other as string;
    });
    choice.focus();
    const said = () => inDialog().queryByText(/^Read, but not used/);
    keys.likeScanner();
    await user.keyboard(`${ADDRESS}{Enter}`);
    const before = said();
    expect(before).toBeInTheDocument();
    keys.likeScanner();
    await user.keyboard(`${ADDRESS}{Enter}`);
    expect(said()).toBeInTheDocument();
    expect(said()).not.toBe(before);
    expect(choice).toHaveValue(chosen);
    expect(read).not.toHaveBeenCalled();
  });

  it('Q-SEC-9, W04.4: a password field below the dialog does not count; beside what is in it a fast text is no scan and is not named', async () => {
    const { user, read } = await open();
    await live();
    render({ render: () => h('main', [h('input', { type: 'password', 'aria-label': 'Below' })]) });
    keys.likeScanner();
    await user.keyboard(`${ADDRESS}{Enter}`);
    expect(inDialog().getByText(/^Read, but not used/)).toHaveTextContent(ADDRESS);
    const password = document.createElement('input');
    password.type = 'password';
    dialog().append(password);
    keys.likeScanner();
    await user.keyboard(`${MILK}{Enter}`);
    await settle();
    expect(read).not.toHaveBeenCalled();
    expect(dialog()).not.toHaveTextContent(MILK);
  });

  it('W04.4, Q-UX-1: so does one with the focus on a notice beside the dialog, which is not pressed', async () => {
    const { user, read } = await open();
    await live();
    const pressed = vi.fn();
    render({ render: () => h('div', { [OUTSIDE_MODALS]: '' }, [h('button', { onClick: pressed }, 'Undo')]) });
    const undo = screen.getByRole('button', { name: 'Undo' });
    undo.focus();
    expect(undo).toHaveFocus(); // the dialog leaves it there
    keys.likeScanner();
    await user.keyboard(`${MILK}{Enter}`);
    await settle();
    expect(pressed).not.toHaveBeenCalled();
    expect(read.mock.calls).toEqual([[MILK]]);
  });
});

describe('a question above the camera (W00.7, Q-UX-1)', () => {
  async function openBelowQuestion(arrange?: (camera: FakeCamera) => void) {
    const app = await open({}, arrange);
    await live();
    const ask = () => render({ components: { UiDialog }, template:
      '<UiDialog open title="Question" close-label="Close question" role="alertdialog"><button>Yes</button></UiDialog>' },
    { global: { plugins } });
    return { ...app, ask };
  }

  it('W04.4: what is being read when the question appears does not count, nor does it confirm a later reading', async () => {
    const { read, camera, ask } = await openBelowQuestion();
    let answer: (codes: { rawValue: string; format: string }[]) => void = () => undefined;
    const codes = [{ rawValue: MILK, format: 'ean_13' }];
    camera.detect.mockImplementationOnce(() => Promise.resolve(codes)).mockImplementationOnce(() => new Promise((resolve) => {
      answer = resolve;
    }));
    await readTimes(camera, camera.detect.mock.calls.length + 2);
    const question = ask();
    await screen.findByRole('alertdialog');
    answer(codes);
    await settle();
    expect(read).not.toHaveBeenCalled();
    question.unmount();
    camera.detect.mockImplementationOnce(() => Promise.resolve(codes)).mockImplementation(() => Promise.resolve([]));
    await readTimes(camera, camera.detect.mock.calls.length + 3);
    expect(read).not.toHaveBeenCalled();
  });

  it('W04.4: a camera that ends takes no focus, not even one that was lost', async () => {
    const { camera, ask } = await openBelowQuestion();
    ask();
    await screen.findByRole('alertdialog');
    await settle();
    (document.activeElement as HTMLElement).blur();
    expect(document.body).toHaveFocus();
    camera.tracks[0]?.dispatchEvent(new Event('ended'));
    await settle();
    expect(screen.getByRole('alert', { hidden: true })).toHaveTextContent(/^The camera no longer delivers/);
    expect(dialog()).not.toContainElement(document.activeElement as HTMLElement);
  });

  it('W04.4: a scan of the hand scanner belongs to the question, wherever the focus is', async () => {
    const { user, read, ask } = await openBelowQuestion();
    ask();
    await screen.findByRole('alertdialog');
    await settle();
    const above = vi.fn();
    document.addEventListener('keydown', above, true);
    (document.activeElement as HTMLElement).blur();
    keys.likeScanner();
    await user.keyboard(`${MILK}{Enter}`);
    document.removeEventListener('keydown', above, true);
    expect(above).toHaveBeenCalledTimes(MILK.length + 1);
    expect(read).not.toHaveBeenCalled();
  });
});

describe('the camera is off, every track (W04.4)', () => {
  it.each([
    ['"Cancel"', (user: User) => user.click(cancel())],
    ['the close button', (user: User) => user.click(inDialog().getByRole('button', { name: 'Close dialog' }))],
    ['Escape', (user: User) => user.keyboard('{Escape}')],
  ])('W04.4: after %s, with the focus back on the button and nothing handed over', async (_how, close) => {
    const { user, read, camera } = await open();
    await live();
    expect(camera.isOff()).toBe(false);
    await close(user);
    await settle();
    await expectClosed(user, camera);
    expect(read).not.toHaveBeenCalled();
    const readings = camera.detect.mock.calls.length;
    camera.sees([MILK]);
    await new Promise((resolve) => setTimeout(resolve, 500));
    expect(camera.detect.mock.calls.length).toBe(readings); // nor does anything go on reading
  });

  it('W04.4: when the component goes for another reason, such as the end of the session', async () => {
    const { unmount, camera } = await open();
    await live();
    unmount();
    expect(camera.isOff()).toBe(true);
  });

  it('W04.4: while the tab is hidden; it comes back with the tab', async () => {
    const { camera, read } = await open();
    await live();
    camera.hideTab(true);
    await nextTick();
    expect(camera.isOff()).toBe(true);
    expect(inDialog().getByRole('status')).toHaveTextContent(/^The camera is starting/);
    expect(camera.requests).toHaveLength(1);
    camera.sees([MILK]);
    camera.hideTab(false);
    await patiently(() => expect(read).toHaveBeenCalledWith(MILK));
    expect(camera.requests).toHaveLength(2);
    expect(camera.isOff()).toBe(true);
  });

  it('W04.4: as soon as a code counts, before anyone hears of it', async () => {
    const camera = installFakeCamera();
    camera.sees([MILK]);
    renderScan(); // the texts
    const isOff = vi.fn(() => camera.isOff());
    render(CameraScanDialog, { props: { check: anyCode, onRead: isOff }, global: { plugins } });
    await patiently(() => expect(isOff.mock.results).toEqual([{ type: 'return', value: true }]));
    await new Promise((resolve) => setTimeout(resolve, 500));
    expect(camera.detect).toHaveBeenCalledTimes(2); // nor does it go on reading
  });

  it('W04.4: a hidden tab that comes back does not ask again for a camera that was refused', async () => {
    const { camera } = await open({}, (device) => device.refuses('NotAllowedError'));
    camera.hideTab(true);
    camera.hideTab(false);
    await settle();
    expect(camera.getUserMedia).toHaveBeenCalledTimes(1);
  });

  it.each([
    ['closed', async (user: User) => user.click(cancel())],
    ['hidden', async (_user: User, camera: FakeCamera) => Promise.resolve(camera.hideTab(true))],
  ])('W04.4: when it is allowed only after the dialog was %s', async (_how, leave) => {
    let allow: () => void = () => undefined;
    const { user, camera } = await open({}, (device) => device.getUserMedia.mockImplementation(() => new Promise((resolve) => {
      allow = () => resolve(device.streamOf('camera1'));
    })));
    expect(inDialog().getByRole('status')).toHaveTextContent(/^The camera is starting. If your browser asks/);
    await leave(user, camera);
    allow();
    await settle();
    expect(camera.tracks).toHaveLength(2);
    expect(camera.isOff()).toBe(true);
    expect(camera.detect).not.toHaveBeenCalled();
  });
});

describe('several cameras (W04.4)', () => {
  it('W04.4: the one facing away from the user is asked for; another can be chosen, the first is off then', async () => {
    const { user, camera } = await open({ cameras: ['Front', ''] });
    await live();
    expect(camera.requests[0]).toMatchObject({ facingMode: { ideal: 'environment' } });
    const choice = inDialog().getByRole('combobox', { name: 'Camera' });
    expect(within(choice).getAllByRole('option').map((option) => plain(option.textContent))).toEqual(['Front', 'Camera 2']);
    expect(choice).toHaveValue('camera1');
    await user.selectOptions(choice, 'Camera 2');
    await live();
    expect(camera.requests[1]).toMatchObject({ deviceId: { exact: 'camera2' } });
    expect(camera.requests[1]).not.toHaveProperty('facingMode');
    expect(camera.tracks.map(({ stop }) => stop.mock.calls.length)).toEqual([1, 1, 0, 0]);
    expect(choice).toHaveValue('camera2');
    expect(choice).toHaveFocus();
  });

  it('W04.4: "Try again" after the chosen camera was unplugged takes another one and offers only those that are there', async () => {
    const { user, camera, read } = await open({ cameras: ['Back', 'Desk', 'Front'] });
    await live();
    const choice = () => inDialog().getByRole('combobox', { name: 'Camera' });
    await user.selectOptions(choice(), 'Desk');
    await live();
    camera.unplugs('camera2');
    await settle();
    expect(inDialog().getByRole('alert')).toHaveTextContent(/^The camera no longer delivers a picture/);
    await user.click(again() as HTMLElement);
    await live();
    expect(camera.requests.at(-1)).toMatchObject({ facingMode: { ideal: 'environment' } });
    expect(within(choice()).getAllByRole('option').map((option) => plain(option.textContent))).toEqual(['Back', 'Front']);
    expect(choice()).toHaveValue('camera1');
    camera.sees([MILK]);
    await patiently(() => expect(read).toHaveBeenCalledWith(MILK));
  });

  it('W04.4: a single camera needs no choice, and the dialog is a modal of the UI kit', async () => {
    await open();
    await live();
    expect(inDialog().queryByRole('combobox')).toBeNull();
    expect((dialog().parentElement as HTMLElement).style.zIndex).toBe(String(LAYER.dialog));
    expect(cancel()).toHaveFocus();
  });
});

describe('no picture (W04.4)', () => {
  it('W04.4: without https or localhost there is no button and nothing in its place', () => {
    installFakeCamera({ secure: false });
    const { container } = renderScan();
    expect(screen.queryByRole('button')).toBeNull();
    expect(container).toBeEmptyDOMElement();
  });

  it.each([
    ['a browser that would ask again', 'NotAllowedError', 'prompt', /^The camera was not allowed\./],
    ['a permission denied for good', 'NotAllowedError', 'denied', /^The camera is blocked for this page\. Allow it in the settings/],
    ['a system that forbids it', 'NotAllowedError', 'granted', /^The camera is blocked for this page/],
    ['no camera', 'NotFoundError', 'prompt', /^No camera was found/],
    ['a chosen camera that is gone', 'OverconstrainedError', 'granted', /^No camera was found/],
    ['a camera in use by another program', 'NotReadableError', 'granted', /Another program is probably using it/],
    ['any other failure', 'TypeError', 'granted', /^The camera could not be started/],
  ] as const)('W04.4: %s has its text, and "Try again" starts anew', async (_what, name, permission, expected) => {
    vi.spyOn(console, 'error').mockImplementation(() => undefined);
    const { user, camera, read } = await open({ permission }, (device) => device.refuses(name));
    expect(inDialog().getByRole('alert')).toHaveTextContent(expected);
    expect(inDialog().queryByRole('status')).toBeNull(); // nothing says that it is starting
    camera.getUserMedia.mockImplementation(() => Promise.resolve(camera.streamOf('camera1')));
    await user.click(again() as HTMLElement);
    await live();
    expect(inDialog().queryByRole('alert')).toBeNull();
    expect(dialog()).toContainElement(document.activeElement as HTMLElement); // the button has gone
    camera.sees([MILK]);
    await patiently(() => expect(read).toHaveBeenCalledWith(MILK));
  });

  it('W04.4: a browser that says nothing about the permission: the text for one that does not ask again', async () => {
    await open({}, (device) => {
      device.refuses('NotAllowedError');
      Object.defineProperty(navigator, 'permissions', { configurable: true, writable: true,
        value: { query: () => Promise.reject(new TypeError('camera')) } });
    });
    expect(inDialog().getByRole('alert')).toHaveTextContent(/^The camera is blocked/);
  });

  it('W04.4: a browser without access to cameras has its text and nothing to try again', async () => {
    await open({}, () => Object.defineProperty(navigator, 'mediaDevices', { configurable: true, writable: true, value: undefined }));
    expect(inDialog().getByRole('alert')).toHaveTextContent(/^This browser cannot use a camera/);
    expect(again()).toBeNull();
  });

  it('W04.4: a dialog opened without https or localhost says why there is no camera', async () => {
    const camera = installFakeCamera({ secure: false });
    renderScan(); // the texts
    render(CameraScanDialog, { props: { check: anyCode }, global: { plugins } });
    await settle();
    expect(inDialog().getByRole('alert')).toHaveTextContent(/not opened through https or localhost/);
    expect(again()).toBeNull();
    expect(camera.getUserMedia).not.toHaveBeenCalled();
  });

  it('W04.4: a camera that is unplugged is said; its other track is off, and it can be tried again', async () => {
    const { camera } = await open();
    await live();
    camera.tracks[0]?.dispatchEvent(new Event('ended'));
    await settle();
    expect(inDialog().getByRole('alert')).toHaveTextContent(/^The camera no longer delivers a picture/);
    expect(camera.isOff()).toBe(true);
    expect(again()).not.toBeNull();
  });

  it('W04.4: a camera that is on but delivers nothing is given up, not waited for without end', async () => {
    const { camera } = await open({}, () => Object.defineProperty(HTMLMediaElement.prototype, 'readyState',
      { configurable: true, writable: true, value: HTMLMediaElement.HAVE_NOTHING }));
    expect(inDialog().getByRole('status')).toHaveTextContent(/^The camera is starting/);
    const now = performance.now();
    vi.spyOn(performance, 'now').mockReturnValue(now + PICTURE_LIMIT_MS + 1000);
    await patiently(() => expect(inDialog().getByRole('alert')).toHaveTextContent(/it delivers no picture/));
    expect(camera.isOff()).toBe(true);
    expect(camera.detect).not.toHaveBeenCalled();
  });

  it('W04.4: a picture the browser refuses to play is a failure', async () => {
    vi.spyOn(console, 'error').mockImplementation(() => undefined);
    const { camera } = await open({}, () => Object.defineProperty(HTMLMediaElement.prototype, 'play',
      { configurable: true, writable: true, value: () => Promise.reject(new DOMException('no', 'NotSupportedError')) }));
    expect(inDialog().getByRole('alert')).toHaveTextContent(/^The camera could not be started/);
    expect(camera.isOff()).toBe(true);
  });

  it('W04.4: a decoder that cannot be loaded is said', async () => {
    vi.spyOn(libraryDecoder, 'createLibraryDecoder').mockImplementation(() => {
      throw new Error('not loaded');
    });
    const { camera } = await open({ formats: null });
    await patiently(() => expect(inDialog().getByRole('alert')).toHaveTextContent(/that reads the codes could not be loaded/));
    expect(camera.isOff()).toBe(true);
  });
});

describe('the decoder (W04.4)', () => {
  const byLibrary = () => vi.spyOn(libraryDecoder, 'createLibraryDecoder')
    .mockReturnValue({ read: () => Promise.resolve([MILK]) });

  it.each([
    ['has none', null],
    ['cannot read every format', ['qr_code', 'ean_13']],
    ['has one without its service', []],
  ])('W04.4: the library reads when the browser %s', async (_what, formats) => {
    byLibrary();
    const { read, camera } = await open({ formats });
    await patiently(() => expect(read).toHaveBeenCalledWith(MILK));
    expect(camera.detect).not.toHaveBeenCalled();
  });

  it('W04.4: the library takes over from a decoder of the browser that fails', async () => {
    byLibrary();
    const { read, camera } = await open({}, (device) => device.detect.mockRejectedValue(new Error('no service')));
    await patiently(() => expect(read).toHaveBeenCalledWith(MILK));
    expect(camera.detect).toHaveBeenCalledTimes(1);
  });

  it('W04.4: a library that fails ends the scan with its text', async () => {
    vi.spyOn(console, 'error').mockImplementation(() => undefined);
    vi.spyOn(libraryDecoder, 'createLibraryDecoder').mockReturnValue({ read: () => Promise.reject(new Error('defect')) });
    const { camera } = await open({ formats: null });
    await patiently(() => expect(inDialog().getByRole('alert')).toHaveTextContent(/^The camera could not be started/));
    expect(camera.isOff()).toBe(true);
  });

  it('W04.4: an ITF code of another length or with a wrong check digit does not count', async () => {
    const { read, camera } = await open({}, (device) => device.detect.mockImplementation(() =>
      Promise.resolve([{ rawValue: '123456', format: 'itf' }])));
    await readTimes(camera, 3);
    expect(read).not.toHaveBeenCalled();
    for (const rawValue of ['10012345678901', '012345678905', '0010012345678902']) { // a wrong check digit, too short, too long
      camera.detect.mockImplementation(() => Promise.resolve([{ rawValue, format: 'itf' }]));
      await readTimes(camera, camera.detect.mock.calls.length + 3);
      expect(read).not.toHaveBeenCalled();
    }
    camera.detect.mockImplementation(() => Promise.resolve([{ rawValue: '10012345678902', format: 'itf' }]));
    await patiently(() => expect(read).toHaveBeenCalledWith('10012345678902'));
  });

  it('FM-P-4: a UPC-E of the browser does not count either, so that every browser gives the same answer', async () => {
    const { read, camera } = await open({}, (device) => device.detect.mockImplementation(() =>
      Promise.resolve([{ rawValue: '01234565', format: 'upc_e' }])));
    await readTimes(camera, 3);
    expect(read).not.toHaveBeenCalled();
    expect(inDialog().queryByText(/^Read, but not used/)).toBeNull();
  });

  it('W04.4: a reason with a key of its own is drawn in the dialog', async () => {
    await open({}, (device) => device.sees([MILK]), () => ({ code: 'X', key: textKey('web.scan.noCode') }));
    await inDialog().findByText(new RegExp(`^Read, but not used: ${MILK}`));
  });
});
