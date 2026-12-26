/** How often a browser that does not announce the pictures of a video is asked for the next one. */
const POLL_MS = 40;

/**
 * Waits for the next picture of a camera: what the promise continues with sees exactly this one, and never the same twice.
 * A camera that stalls has no next picture, so what was read in its last one is never confirmed by itself.
 */
export function framesOf(video: HTMLVideoElement, signal: AbortSignal): () => Promise<void> {
  if ('requestVideoFrameCallback' in video) {
    return () => new Promise((resolve) => {
      const aborted = (): void => {
        video.cancelVideoFrameCallback(id);
        resolve();
      };
      const id = video.requestVideoFrameCallback(() => {
        signal.removeEventListener('abort', aborted);
        resolve();
      });
      signal.addEventListener('abort', aborted, { once: true });
    });
  }
  const older: HTMLVideoElement = video;
  let seen = -1;
  return async () => {
    while (!signal.aborted && (older.readyState < HTMLMediaElement.HAVE_CURRENT_DATA || older.currentTime === seen)) {
      await new Promise((resolve) => setTimeout(resolve, POLL_MS));
    }
    seen = older.currentTime;
  };
}
