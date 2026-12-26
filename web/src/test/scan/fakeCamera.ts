import { configure } from '@testing-library/vue';
import { onTestFinished, vi, type Mock } from 'vitest';

/** Two readings take their time on a busy machine; only the time limit of the test ends the wait. */
const PATIENCE_MS = 30_000;
configure({ asyncUtilTimeout: PATIENCE_MS });
export const patiently = <T>(expected: () => T | Promise<T>): Promise<T> => vi.waitFor(expected, { timeout: PATIENCE_MS });

/** Test support only (W04.4): a device with cameras and a browser that reads codes; what is in the picture is said by the test. */
export const NEEDED_FORMATS = ['ean_13', 'ean_8', 'upc_e', 'code_128', 'itf', 'qr_code'];

export class FakeTrack extends EventTarget {
  readonly kind = 'video';
  readonly stop: Mock<() => void> = vi.fn();
  constructor(readonly deviceId: string) {
    super();
  }
  getSettings(): MediaTrackSettings {
    return { deviceId: this.deviceId };
  }
}

export interface FakeCameraOptions {
  secure?: boolean;
  /** The names of the cameras; their ids are `camera1`, `camera2`, … */
  cameras?: string[];
  /** `null`: the browser has no decoder of its own. */
  formats?: string[] | null;
  permission?: PermissionState;
  /** `false`: an older browser, which says only how long the video has been playing. */
  announcesFrames?: boolean;
}

/** A new picture comes after so many milliseconds. */
const FRAME_MS = 15;

function define(target: object, property: string, value: unknown): void {
  const before = Object.getOwnPropertyDescriptor(target, property);
  Object.defineProperty(target, property, { configurable: true, writable: true, value });
  onTestFinished(() => {
    if (before === undefined) {
      Reflect.deleteProperty(target, property);
    } else {
      Object.defineProperty(target, property, before);
    }
  });
}

export function installFakeCamera({
  secure = true, cameras = ['Back camera'], formats = [...NEEDED_FORMATS, 'upc_a'], permission = 'prompt',
  announcesFrames = true,
}: FakeCameraOptions = {}) {
  const tracks: FakeTrack[] = [];
  /** What the next readings see, one entry each; then the last one for ever. */
  let readings: string[][] = [[]];
  const requests: MediaTrackConstraints[] = [];
  let framesLeft = Infinity;
  let time = 0;
  const devices = cameras.map((label, index) => ({ kind: 'videoinput', deviceId: `camera${index + 1}`, label }));

  /** Two tracks: every one of them must be stopped. */
  function streamOf(deviceId: string) {
    const [picture, other] = [new FakeTrack(deviceId), new FakeTrack(deviceId)];
    tracks.push(picture, other);
    return { getTracks: () => [picture, other], getVideoTracks: () => [picture] };
  }
  const getUserMedia = vi.fn(({ video }: { video: MediaTrackConstraints }): Promise<unknown> => {
    requests.push(video);
    const wanted = (video.deviceId as ConstrainDOMStringParameters | undefined)?.exact as string | undefined;
    return devices.some(({ deviceId }) => deviceId === (wanted ?? deviceId))
      ? Promise.resolve(streamOf(wanted ?? devices[0]?.deviceId ?? ''))
      : Promise.reject(new DOMException('gone', 'OverconstrainedError'));
  });
  const detect = vi.fn(() => {
    const codes = (readings.length > 1 ? readings.shift() : readings[0]) ?? [];
    return Promise.resolve(codes.map((rawValue) => ({ rawValue, format: 'ean_13' })));
  });

  define(window, 'isSecureContext', secure);
  define(navigator, 'mediaDevices', { getUserMedia, enumerateDevices: () => Promise.resolve(
    [{ kind: 'audioinput', deviceId: 'microphone', label: 'Microphone' }, ...devices]) });
  define(navigator, 'permissions', { query: () => Promise.resolve({ state: permission }) });
  define(HTMLMediaElement.prototype, 'play', () => Promise.resolve());
  define(HTMLMediaElement.prototype, 'readyState', HTMLMediaElement.HAVE_ENOUGH_DATA);
  if (announcesFrames) {
    define(HTMLVideoElement.prototype, 'requestVideoFrameCallback', function announce(this: HTMLVideoElement, seen: () => void) {
      const waiting = window.setInterval(() => {
        if (framesLeft > 0 && this.readyState >= HTMLMediaElement.HAVE_CURRENT_DATA) {
          framesLeft -= 1;
          clearInterval(waiting);
          seen();
        }
      }, FRAME_MS);
      return waiting;
    });
    define(HTMLVideoElement.prototype, 'cancelVideoFrameCallback', (id: number) => clearInterval(id));
  } else {
    Object.defineProperty(HTMLMediaElement.prototype, 'currentTime', { configurable: true, get: () => {
      if (framesLeft > 0) {
        framesLeft -= 1;
        time += FRAME_MS;
      }
      return time;
    } });
    onTestFinished(() => {
      Reflect.deleteProperty(HTMLMediaElement.prototype, 'currentTime');
    });
  }
  define(HTMLVideoElement.prototype, 'videoWidth', 1280);
  define(HTMLVideoElement.prototype, 'videoHeight', 720);
  if (formats !== null) {
    vi.stubGlobal('BarcodeDetector', class {
      static getSupportedFormats = () => Promise.resolve(formats);
      detect = detect;
    });
  }

  return {
    tracks, requests, getUserMedia, detect, streamOf,
    /** What the camera sees from now on; several: one reading each, then the last. */
    sees(...pictures: string[][]): void {
      readings = [...pictures];
    },
    /** The camera delivers so many more pictures and then stalls, still showing the last. */
    stallsAfter(frames: number): void {
      framesLeft = frames;
    },
    /** The device has this camera no longer; what it delivered ends. */
    unplugs(deviceId: string): void {
      devices.splice(devices.findIndex((device) => device.deviceId === deviceId), 1);
      tracks.filter((track) => track.deviceId === deviceId).forEach((track) => track.dispatchEvent(new Event('ended')));
    },
    /** The browser refuses the camera with an error of this name. */
    refuses(name: string): void {
      getUserMedia.mockRejectedValue(new DOMException('refused', name));
    },
    /** The state of the tab, as when the user chooses another one and comes back. */
    hideTab(hidden: boolean): void {
      define(document, 'hidden', hidden);
      document.dispatchEvent(new Event('visibilitychange'));
    },
    isOff: (): boolean => tracks.length > 0 && tracks.every(({ stop }) => stop.mock.calls.length > 0),
  };
}
export type FakeCamera = ReturnType<typeof installFakeCamera>;
