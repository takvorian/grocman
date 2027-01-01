import { onBeforeUnmount, onMounted, readonly, ref, shallowRef, type Ref, type ShallowRef } from 'vue';
import { developerLog } from '@/shared/composables/developerLog';
import type { ValidationMessage } from '@/shared/form';
import { CameraError, openCamera, type Camera, type CameraProblem } from './camera';
import { codeOf } from './codeText';
import { createDecoder } from './decoder';
import { framesOf } from './frames';
import { saidAnew } from './scanNotice';

/** The least time between two readings: the hand has moved, and the device has other things to do. */
export const MIN_PAUSE_MS = 200;
/** A slow device rests longer: reading takes at most a third of its time. */
const REST_PER_READING = 2;
/** A camera that is on and delivers nothing for so long is given up. */
export const PICTURE_LIMIT_MS = 10_000;

/** Whether a code counts at the place that asked for it: the reason if not. */
export type CodeCheck = (code: string) => ValidationMessage | undefined;

/** A code that was read, but is none for this place. */
export interface RefusedCode {
  readonly code: string;
  readonly reason: ValidationMessage;
  /** Another one with every scan (`saidAnew`); the camera, which goes on seeing a code, says it once. */
  readonly count: number;
}

export interface CameraScanOptions {
  video: Readonly<ShallowRef<HTMLVideoElement | null>>;
  check: CodeCheck;
  /** A question or another dialog lies above the picture: nothing is read until it has gone. */
  isCovered: () => boolean;
  /** Called once, when the camera is off already. */
  read: (code: string) => void;
}

export interface CameraScan {
  /** The camera delivers a picture; without it and without a problem it is being started. */
  readonly isLive: Readonly<Ref<boolean>>;
  readonly problem: Readonly<Ref<CameraProblem | undefined>>;
  readonly refused: Readonly<ShallowRef<RefusedCode | undefined>>;
  readonly cameras: Readonly<ShallowRef<readonly Camera[]>>;
  /** The id of the camera in use. */
  readonly camera: Readonly<Ref<string>>;
  /** Starts anew, with another camera if one is named. */
  restart(camera?: string): Promise<void>;
  /** A code that is certain, such as one from a hand scanner. */
  take(code: string): void;
}

const pause = (milliseconds: number): Promise<void> => new Promise((resolve) => setTimeout(resolve, milliseconds));

/**
 * W04.4, W05.1, W27.1: reads codes with the camera while its component is shown. A code counts when two readings in a row,
 * of two different pictures, have it; one that is none for this place is named, and the camera stays on. The camera is off,
 * every track of it, as soon as a code was taken, the component goes for whatever reason, the tab is hidden (it comes back
 * with the tab) or a problem arises: each of these aborts the one signal the camera depends on. Nothing of the picture is
 * kept.
 */
export function useCameraScan({ video, check, isCovered, read }: CameraScanOptions): CameraScan {
  const isLive = ref(false);
  const problem = ref<CameraProblem>();
  const refused = shallowRef<RefusedCode>();
  const cameras = shallowRef<readonly Camera[]>([]);
  const camera = ref('');
  let isDone = false;
  let running = new AbortController();

  function stop(): void {
    running.abort();
    isLive.value = false;
    if (video.value !== null) {
      video.value.srcObject = null;
    }
  }

  function failed(error: unknown): void {
    stop();
    if (error instanceof CameraError) {
      problem.value = error.problem;
    } else {
      problem.value = 'FAILED';
      developerLog('camera scan', error);
    }
  }

  async function restart(id = camera.value): Promise<void> {
    stop();
    running = new AbortController();
    const { signal } = running;
    problem.value = undefined;
    refused.value = undefined;
    camera.value = id;
    try {
      const opened = await openCamera(signal, id);
      signal.throwIfAborted();
      cameras.value = opened.cameras;
      camera.value = opened.id;
      opened.stream.getVideoTracks().forEach((track) => track.addEventListener('ended', () => {
        if (!signal.aborted) {
          failed(new CameraError('ENDED'));
        }
      }));
      await readCodes(signal, show(signal, opened.stream));
    } catch (error) {
      if (!signal.aborted) {
        failed(error);
      }
    }
  }

  /** Does not wait for the picture: a camera that delivers none would never answer (`PICTURE_LIMIT_MS`). */
  function show(signal: AbortSignal, stream: MediaStream): HTMLVideoElement {
    const picture = video.value;
    if (picture === null) {
      throw new CameraError('FAILED');
    }
    picture.srcObject = stream;
    picture.play().catch((error: unknown) => {
      if (!signal.aborted) {
        failed(error);
      }
    });
    return picture;
  }

  async function readCodes(signal: AbortSignal, picture: HTMLVideoElement): Promise<void> {
    const decoder = await createDecoder();
    const nextFrame = framesOf(picture, signal);
    giveUpWithoutPicture(signal);
    let before: readonly string[] = [];
    while (!signal.aborted) {
      await nextFrame(); // nothing between this and the reading: another picture could come
      const start = performance.now();
      if (!signal.aborted && picture.videoWidth > 0) {
        isLive.value = true;
        const codes = isCovered() ? [] : await decoder.read(picture);
        if (signal.aborted) {
          return;
        }
        const counted = isCovered() ? [] : codes.filter((code) => codeOf(code) !== ''); // a question can come meanwhile
        judge(counted.filter((code) => before.includes(code)));
        before = counted;
      }
      await pause(Math.max(MIN_PAUSE_MS, REST_PER_READING * (performance.now() - start)));
    }
  }

  function giveUpWithoutPicture(signal: AbortSignal): void {
    const opened = performance.now();
    const watch = setInterval(() => {
      if (signal.aborted || isLive.value) {
        clearInterval(watch);
      } else if (performance.now() - opened > PICTURE_LIMIT_MS) {
        failed(new CameraError('FAILED'));
      }
    }, MIN_PAUSE_MS);
  }

  /** A package can show a second code, such as the address of its maker: the one that counts here wins. */
  function judge(codes: readonly string[]): void {
    const wanted = codes.find((code) => check(code) === undefined) ?? codes[0];
    if (wanted !== undefined && (refused.value?.code !== wanted || check(wanted) === undefined)) {
      take(wanted);
    }
  }

  function take(code: string): void {
    const reason = check(code);
    if (reason !== undefined) {
      refused.value = saidAnew({ code, reason });
    } else if (!isDone) {
      isDone = true;
      stop();
      read(code);
    }
  }

  function visibilityChanged(): void {
    if (document.hidden) {
      stop();
    } else if (problem.value === undefined && !isDone) {
      void restart();
    }
  }

  onMounted(() => {
    document.addEventListener('visibilitychange', visibilityChanged);
    void restart();
  });
  onBeforeUnmount(() => {
    document.removeEventListener('visibilitychange', visibilityChanged);
    stop();
  });

  return {
    isLive: readonly(isLive), problem: readonly(problem), refused: readonly(refused), cameras: readonly(cameras),
    camera: readonly(camera), restart, take,
  };
}
