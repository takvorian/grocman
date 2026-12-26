/** Why there is no picture; each has a text of its own (`PROBLEM_TEXTS` in CameraScanDialog.vue). */
export type CameraProblem =
  /** The page was opened over plain http: browsers offer no camera there. */
  | 'INSECURE'
  /** The browser has no way to a camera. */
  | 'UNSUPPORTED'
  /** Not allowed this time; the browser asks again. */
  | 'DENIED'
  /** Not allowed, and the browser (or the operating system) does not ask again. */
  | 'BLOCKED'
  | 'NO_CAMERA'
  | 'IN_USE'
  /** The picture stopped by itself: unplugged, or the permission was withdrawn. */
  | 'ENDED'
  /** Anything else, also a camera that never delivers a picture. */
  | 'FAILED'
  /** The program that reads the codes could not be loaded. */
  | 'NO_DECODER';

export class CameraError extends Error {
  constructor(readonly problem: CameraProblem, options?: ErrorOptions) {
    super(problem, options);
  }
}

export interface Camera {
  readonly id: string;
  /** As the browser names it; empty when it does not. */
  readonly name: string;
}

export interface OpenCamera {
  readonly stream: MediaStream;
  /** The camera in use. */
  readonly id: string;
  /** Every camera of the device; browsers name them only once one may be used. */
  readonly cameras: readonly Camera[];
}

/** Enough for the bars of a whole package in the picture; the browser chooses the nearest it has. */
const PICTURE = { width: { ideal: 1280 }, height: { ideal: 720 } };

/** Names of the errors of `getUserMedia` (Media Capture and Streams). */
const PROBLEMS: Partial<Record<string, CameraProblem>> = {
  NotFoundError: 'NO_CAMERA',
  OverconstrainedError: 'NO_CAMERA',
  NotReadableError: 'IN_USE',
  AbortError: 'IN_USE',
};
const NOT_ALLOWED = 'NotAllowedError';

/** Browsers offer a camera only to pages from https or localhost; elsewhere nothing of it is shown. */
export function isCameraOffered(): boolean {
  return  window.isSecureContext;
}

/** What the browser says about the permission after a refusal; one that cannot say counts as "does not ask again". */
async function refusal(): Promise<CameraProblem> {
  try {
    const { state } = await navigator.permissions.query({ name: 'camera' });
    return state === 'prompt' ? 'DENIED' : 'BLOCKED';
  } catch {
    return 'BLOCKED';
  }
}

async function problemOf(error: unknown): Promise<CameraProblem> {
  const name = error instanceof Error || error instanceof DOMException ? error.name : '';
  return name === NOT_ALLOWED ? refusal() : PROBLEMS[name] ?? 'FAILED';
}

function mediaDevices(): MediaDevices {
  if (!isCameraOffered()) {
    throw new CameraError('INSECURE');
  }
  const devices = (navigator as { mediaDevices?: Partial<MediaDevices> }).mediaDevices;
  if (devices?.getUserMedia === undefined) {
    throw new CameraError('UNSUPPORTED');
  }
  return devices as MediaDevices;
}

function stopTracks(stream: MediaStream): void {
  stream.getTracks().forEach((track) => track.stop());
}

/** Only a help to choose: without the list the camera in use goes on. */
async function camerasOf(devices: MediaDevices): Promise<Camera[]> {
  try {
    return (await devices.enumerateDevices()).filter(({ kind, deviceId }) => kind === 'videoinput' && deviceId !== '')
      .map(({ deviceId, label }) => ({ id: deviceId, name: label }));
  } catch {
    return [];
  }
}

/**
 * W04.4: opens a camera, the one facing away from the user when `id` names none or one that is gone. The camera is on until `signal`
 * aborts: that stops every track, whenever it happens, also when the user allows the camera only afterwards.
 */
export async function openCamera(signal: AbortSignal, id: string): Promise<OpenCamera> {
  const devices = mediaDevices();
  const wanted = id === '' ? { facingMode: { ideal: 'environment' } } : { deviceId: { exact: id } };
  let stream: MediaStream;
  try {
    stream = await devices.getUserMedia({ audio: false, video: { ...PICTURE, ...wanted } });
  } catch (error) {
    const problem = await problemOf(error);
    if (problem === 'NO_CAMERA' && id !== '') { // unplugged since it was chosen: another one may be there
      signal.throwIfAborted();
      return openCamera(signal, '');
    }
    throw new CameraError(problem, { cause: error });
  }
  if (signal.aborted) {
    stopTracks(stream);
  }
  signal.throwIfAborted();
  signal.addEventListener('abort', () => stopTracks(stream), { once: true });
  const cameras = await camerasOf(devices);
  return { stream, cameras, id: stream.getVideoTracks()[0]?.getSettings().deviceId ?? id };
}
