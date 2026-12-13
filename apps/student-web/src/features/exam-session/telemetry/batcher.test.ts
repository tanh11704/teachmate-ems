import { ApiError } from "@teachmate/api-client";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { createTelemetryBatcher } from "./batcher";
import type { CbtTelemetryEvent } from "./events";

declare const process: {
  on(event: "unhandledRejection", listener: (reason: unknown) => void): void;
  off(event: "unhandledRejection", listener: (reason: unknown) => void): void;
};

const questionId = "test-question";
const attemptId = "test-attempt";
const occurredAt = "2026-12-04T09:35:00.000Z";

function event(index: number, id = questionId): CbtTelemetryEvent {
  return {
    eventId: `00000000-0000-4000-8000-${String(index).padStart(12, "0")}`,
    eventType: "question.opened",
    schemaVersion: 1,
    attemptId,
    questionId: id,
    occurredAt,
    payload: { attemptId, questionId: id, index, timestamp: occurredAt },
  };
}

beforeEach(() => vi.useFakeTimers());
afterEach(() => vi.useRealTimers());

it("flushes at the batch limit and at the interval with no overlapping sends", async () => {
  let resolveFirst = () => {};
  const send = vi
    .fn<(events: CbtTelemetryEvent[]) => Promise<void>>()
    .mockImplementationOnce(
      () =>
        new Promise<void>((resolve) => {
          resolveFirst = resolve;
        }),
    )
    .mockResolvedValue(undefined);
  const batcher = createTelemetryBatcher({ send, maxBatchSize: 2 });
  batcher.enqueue(event(1));
  expect(send).not.toHaveBeenCalled();
  batcher.enqueue(event(2));
  expect(send).toHaveBeenCalledExactlyOnceWith([event(1), event(2)], { keepalive: false });

  batcher.enqueue(event(3));
  batcher.enqueue(event(4));
  batcher.flush({ keepalive: false });
  await vi.advanceTimersByTimeAsync(5000);
  expect(send).toHaveBeenCalledTimes(1);
  resolveFirst();
  await vi.advanceTimersByTimeAsync(0);
  expect(send).toHaveBeenNthCalledWith(2, [event(3), event(4)], { keepalive: false });

  batcher.enqueue(event(5));
  await vi.advanceTimersByTimeAsync(4999);
  expect(send).toHaveBeenCalledTimes(2);
  await vi.advanceTimersByTimeAsync(1);
  expect(send).toHaveBeenNthCalledWith(3, [event(5)], { keepalive: false });
});

it("retries with stable IDs and capped exponential backoff, then forgets successful events", async () => {
  const send = vi.fn().mockRejectedValue(new ApiError(503, {}));
  const batcher = createTelemetryBatcher({ send });
  batcher.enqueue(event(1));
  batcher.flush({ keepalive: false });
  await vi.advanceTimersByTimeAsync(0);
  for (const [index, delay] of [5000, 10000, 20000, 40000, 60000, 60000].entries()) {
    batcher.flush({ keepalive: true });
    await vi.advanceTimersByTimeAsync(delay - 1);
    expect(send).toHaveBeenCalledTimes(index + 1);
    if (index === 5) send.mockResolvedValue(undefined);
    await vi.advanceTimersByTimeAsync(1);
    expect(send).toHaveBeenNthCalledWith(index + 2, [event(1)], { keepalive: false });
  }
  await vi.advanceTimersByTimeAsync(120_000);
  expect(send).toHaveBeenCalledTimes(7);
});

it.each([0, 401, 403, 404])("retries HTTP or network status %s", async (status) => {
  const send = vi.fn().mockRejectedValueOnce(new ApiError(status, {})).mockResolvedValue(undefined);
  const batcher = createTelemetryBatcher({ send, maxBatchSize: 1 });
  batcher.enqueue(event(1));
  await vi.advanceTimersByTimeAsync(5000);
  expect(send).toHaveBeenCalledTimes(2);
  expect(send).toHaveBeenLastCalledWith([event(1)], { keepalive: false });
});

it.each([400, 422])("drops an entire rejected batch with status %s", async (status) => {
  const send = vi.fn().mockRejectedValueOnce(new ApiError(status, {})).mockResolvedValue(undefined);
  const batcher = createTelemetryBatcher({ send, maxBatchSize: 2 });
  batcher.enqueue(event(1));
  batcher.enqueue(event(2));
  batcher.enqueue(event(3));
  await vi.advanceTimersByTimeAsync(60_000);
  expect(send).toHaveBeenCalledTimes(2);
  expect(send).toHaveBeenLastCalledWith([event(3)], { keepalive: false });
});

it("keeps the newest 500 events after failed sends and retries the retained prefix first", async () => {
  const send = vi
    .fn<(events: CbtTelemetryEvent[]) => Promise<void>>()
    .mockRejectedValue(new ApiError(500, {}));
  const batcher = createTelemetryBatcher({ send });
  for (let index = 1; index <= 501; index++) batcher.enqueue(event(index));

  await vi.advanceTimersByTimeAsync(5000);
  expect(send).toHaveBeenCalledTimes(2);
  expect(send.mock.calls[1][0][0]).toEqual(event(2));
  send.mockClear().mockResolvedValue(undefined);
  await vi.advanceTimersByTimeAsync(10_000);
  expect(send.mock.calls.flatMap(([batch]) => batch)).toEqual(
    Array.from({ length: 500 }, (_, index) => event(index + 2)),
  );
});

it("accounts for overflow while a batch is in flight and keeps newer events after success", async () => {
  let resolveFirst = () => {};
  const send = vi
    .fn()
    .mockImplementationOnce(
      () =>
        new Promise<void>((resolve) => {
          resolveFirst = resolve;
        }),
    )
    .mockResolvedValue(undefined);
  const batcher = createTelemetryBatcher({ send, maxBatchSize: 2, maxBuffered: 3 });
  for (let index = 1; index <= 4; index++) batcher.enqueue(event(index));
  resolveFirst();
  await vi.advanceTimersByTimeAsync(0);
  expect(send).toHaveBeenCalledTimes(2);
  expect(send).toHaveBeenLastCalledWith([event(3), event(4)], { keepalive: false });
});

it("splits keepalive batches by serialized UTF-8 size", async () => {
  const send = vi.fn<(events: CbtTelemetryEvent[]) => Promise<void>>().mockResolvedValue(undefined);
  const batcher = createTelemetryBatcher({ send });
  const events = [event(1, "ệ".repeat(6000)), event(2, "ệ".repeat(6000)), event(3)];
  for (const entry of events) batcher.enqueue(entry);
  batcher.flush({ keepalive: true });
  await vi.advanceTimersByTimeAsync(0);
  expect(send).toHaveBeenNthCalledWith(1, events.slice(0, 1), { keepalive: true });
  expect(send).toHaveBeenNthCalledWith(2, events.slice(1), { keepalive: true });
  for (const [batch] of send.mock.calls) {
    expect(new TextEncoder().encode(JSON.stringify({ events: batch })).length).toBeLessThan(60_000);
  }
});

it("contains rejections and stops retries and timers on dispose", async () => {
  const unhandled = vi.fn();
  process.on("unhandledRejection", unhandled);
  try {
    const send = vi.fn().mockRejectedValue(new Error("test failure"));
    const batcher = createTelemetryBatcher({ send, maxBatchSize: 1 });
    batcher.enqueue(event(1));
    await vi.advanceTimersByTimeAsync(0);
    expect(vi.getTimerCount()).toBe(1);
    batcher.dispose();
    batcher.enqueue(event(2));
    batcher.flush({ keepalive: true });
    await vi.advanceTimersByTimeAsync(120_000);
    expect(vi.getTimerCount()).toBe(0);
    expect(send).toHaveBeenCalledTimes(1);
    expect(unhandled).not.toHaveBeenCalled();
  } finally {
    process.off("unhandledRejection", unhandled);
  }
});
