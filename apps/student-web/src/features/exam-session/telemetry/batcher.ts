import { ApiError } from "@teachmate/api-client";
import type { CbtTelemetryEvent } from "./events";

export type TelemetrySendOptions = { keepalive: boolean };

type BatcherOptions = {
  send: (events: CbtTelemetryEvent[], options: TelemetrySendOptions) => Promise<void>;
  maxBatchSize?: number;
  flushIntervalMs?: number;
  maxBuffered?: number;
  maxBackoffMs?: number;
  setTimeout?: typeof globalThis.setTimeout;
  clearTimeout?: typeof globalThis.clearTimeout;
};

const KEEPALIVE_MAX_BYTES = 60_000;
const EMPTY_BATCH_BYTES = '{"events":[]}'.length;

function keepaliveCount(events: CbtTelemetryEvent[]): number {
  const encoder = new TextEncoder();
  let bytes = EMPTY_BATCH_BYTES;
  let count = 0;
  for (const event of events) {
    bytes += encoder.encode(JSON.stringify(event)).length + (count > 0 ? 1 : 0);
    if (bytes > KEEPALIVE_MAX_BYTES) break;
    count++;
  }
  return count;
}

export function createTelemetryBatcher({
  send,
  maxBatchSize = 50,
  flushIntervalMs = 5000,
  maxBuffered = 500,
  maxBackoffMs = 60_000,
  setTimeout: setTimer = globalThis.setTimeout,
  clearTimeout: clearTimer = globalThis.clearTimeout,
}: BatcherOptions) {
  const batchSize = Math.min(maxBatchSize, 100);
  const buffer: CbtTelemetryEvent[] = [];
  let timer: ReturnType<typeof setTimer> | undefined;
  let disposed = false;
  let sending = false;
  let retainedInFlight = 0;
  let keepalivePending = false;
  let retryDelay = 0;

  function cancelTimer() {
    if (timer !== undefined) {
      clearTimer(timer);
      timer = undefined;
    }
  }

  function schedule() {
    if (disposed || sending || buffer.length === 0) return;
    if (retryDelay === 0 && (buffer.length >= batchSize || keepalivePending)) {
      startSend(keepalivePending);
    } else if (timer === undefined) {
      timer = setTimer(() => startSend(false), retryDelay || flushIntervalMs);
    }
  }

  function startSend(keepalive: boolean) {
    cancelTimer();
    void sendNext(keepalive);
  }

  async function sendNext(keepalive: boolean) {
    sending = true;
    try {
      let events = buffer.slice(0, batchSize);
      if (keepalive) {
        const count = keepaliveCount(events);
        // A single oversized event can still be sent with a normal request.
        keepalive = count > 0;
        events = events.slice(0, count || 1);
      }
      retainedInFlight = events.length;
      await send(events, { keepalive });
      buffer.splice(0, retainedInFlight);
      retryDelay = 0;
    } catch (error) {
      if (error instanceof ApiError && (error.status === 400 || error.status === 422)) {
        buffer.splice(0, retainedInFlight);
        retryDelay = 0;
      } else {
        // The unacknowledged prefix is still in the buffer, with its original event IDs.
        retryDelay = Math.min(maxBackoffMs, retryDelay ? retryDelay * 2 : flushIntervalMs);
        keepalivePending = false;
      }
    } finally {
      sending = false;
      retainedInFlight = 0;
      if (buffer.length === 0) keepalivePending = false;
      schedule();
    }
  }

  return {
    enqueue(event: CbtTelemetryEvent) {
      if (disposed) return;
      buffer.push(event);
      const overflow = buffer.length - maxBuffered;
      if (overflow > 0) {
        buffer.splice(0, overflow);
        retainedInFlight = Math.max(0, retainedInFlight - overflow);
      }
      schedule();
    },
    flush({ keepalive }: TelemetrySendOptions) {
      if (disposed || buffer.length === 0 || retryDelay > 0) return;
      keepalivePending ||= keepalive;
      if (!sending) startSend(keepalivePending);
    },
    dispose() {
      disposed = true;
      cancelTimer();
      buffer.length = 0;
      retainedInFlight = 0;
    },
  };
}
