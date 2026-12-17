// @vitest-environment jsdom
import { StrictMode } from "react";
import { act, cleanup, fireEvent, render, screen } from "@testing-library/react";
import type { LoginSession } from "@teachmate/auth";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import type { StudentAttempt } from "../api";
import type { CbtTelemetryEvent } from "./events";
import { useAttemptTelemetry } from "./useAttemptTelemetry";

const attempt: StudentAttempt = {
  attemptId: "test-attempt",
  assignmentId: "test-assignment",
  attemptNumber: 1,
  maxAttempts: 1,
  status: "IN_PROGRESS",
  startedAt: "2026-12-04T09:30:00Z",
  deadline: "2026-12-04T10:00:00Z",
  serverTime: "2026-12-04T09:35:00Z",
  durationSeconds: 1800,
  title: "Test attempt",
  assessmentType: "QUIZ",
  items: [
    {
      position: 1,
      questionId: "q1",
      type: "MULTIPLE_CHOICE",
      content: "Test question",
      options: [{ itemKey: "A", content: "Test option" }],
      expectedTimeSeconds: 60,
    },
  ],
};
const session: LoginSession = {
  accessToken: "test-token",
  expiresAt: "2099-01-01T00:00:00Z",
  user: { id: "test-student", email: "test@example.invalid", avatarUrl: "", memberships: [] },
};

function Harness({
  enabled,
  currentAttempt = attempt,
  currentSession = session,
  tenantId = "test-tenant",
  saveAnswer,
  submit,
}: {
  enabled?: boolean;
  currentAttempt?: StudentAttempt | null;
  currentSession?: LoginSession;
  tenantId?: string;
  saveAnswer?: (id: string, answer: string) => Promise<void>;
  submit?: (id: string) => Promise<void>;
}) {
  const telemetry = useAttemptTelemetry(
    currentSession,
    tenantId,
    currentAttempt,
    enabled === undefined ? undefined : { enabled },
  );
  return (
    <>
      <button onClick={() => telemetry.openQuestion("q1")}>Open</button>
      <button
        onClick={() => {
          telemetry.answer("q1", "A");
          if (currentAttempt) void saveAnswer?.(currentAttempt.attemptId, "A");
        }}
      >
        Answer
      </button>
      <button
        onClick={() => {
          if (currentAttempt) void submit?.(currentAttempt.attemptId);
        }}
      >
        Submit
      </button>
    </>
  );
}

function click(name: string) {
  fireEvent.click(screen.getByRole("button", { name }));
}

const startFetch = () =>
  vi
    .fn<typeof globalThis.fetch>()
    .mockImplementation(async () => new Response(null, { status: 202 }));
type MockFetch = ReturnType<typeof startFetch>;

function eventsIn(init?: RequestInit): CbtTelemetryEvent[] {
  return (JSON.parse(String(init?.body)) as { events: CbtTelemetryEvent[] }).events;
}

async function hide(state: DocumentVisibilityState = "hidden") {
  vi.spyOn(document, "visibilityState", "get").mockReturnValue(state);
  await act(() => {
    fireEvent(document, new Event("visibilitychange"));
  });
}

let fetch: MockFetch;

beforeEach(() => {
  vi.useFakeTimers();
  fetch = startFetch();
  vi.stubGlobal("fetch", fetch);
});

afterEach(() => {
  cleanup();
  vi.useRealTimers();
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
});

it.each([
  ["default disabled", undefined, attempt],
  ["explicitly disabled", false, attempt],
  ["expired", true, { ...attempt, status: "EXPIRED" }],
  ["missing attempt", true, null],
] as const)("is a no-op with %s", async (_label, enabled, currentAttempt) => {
  const listenOnDocument = vi.spyOn(document, "addEventListener");
  const listenOnWindow = vi.spyOn(window, "addEventListener");
  const { unmount } = render(<Harness enabled={enabled} currentAttempt={currentAttempt} />);
  click("Open");
  click("Answer");
  await hide();
  unmount();
  await vi.advanceTimersByTimeAsync(60_000);
  expect(listenOnDocument.mock.calls.some(([type]) => type === "visibilitychange")).toBe(false);
  expect(listenOnWindow.mock.calls.some(([type]) => type === "pagehide")).toBe(false);
  expect(fetch).not.toHaveBeenCalled();
});

it("flushes with keepalive on hidden and pagehide without recording a skip", async () => {
  render(<Harness enabled />);
  click("Open");
  await hide("visible");
  expect(fetch).not.toHaveBeenCalled();
  await hide();
  click("Answer");
  await act(() => {
    fireEvent(window, new Event("pagehide"));
  });

  expect(fetch).toHaveBeenCalledTimes(2);
  expect(fetch.mock.calls.map(([, init]) => init?.keepalive)).toEqual([true, true]);
  expect(
    fetch.mock.calls.flatMap(([, init]) => eventsIn(init).map(({ eventType }) => eventType)),
  ).toEqual(["question.opened", "answer.selected"]);
});

it("flushes pending events and removes exactly the registered listeners on unmount", async () => {
  const addOnDocument = vi.spyOn(document, "addEventListener");
  const addOnWindow = vi.spyOn(window, "addEventListener");
  const removeOnDocument = vi.spyOn(document, "removeEventListener");
  const removeOnWindow = vi.spyOn(window, "removeEventListener");
  const { unmount } = render(
    <StrictMode>
      <Harness enabled />
    </StrictMode>,
  );
  click("Open");
  unmount();
  await vi.advanceTimersByTimeAsync(60_000);

  const hiddenListeners = addOnDocument.mock.calls.filter(([type]) => type === "visibilitychange");
  const pagehideListeners = addOnWindow.mock.calls.filter(([type]) => type === "pagehide");
  expect(hiddenListeners.length).toBeGreaterThan(0);
  expect(pagehideListeners.length).toBeGreaterThan(0);
  for (const [, listener] of hiddenListeners) {
    expect(removeOnDocument).toHaveBeenCalledWith("visibilitychange", listener);
  }
  for (const [, listener] of pagehideListeners) {
    expect(removeOnWindow).toHaveBeenCalledWith("pagehide", listener);
  }
  expect(fetch).toHaveBeenCalledTimes(1);
  const [, init] = fetch.mock.calls[0];
  expect(init?.keepalive).toBe(true);
  expect(eventsIn(init).map(({ eventType }) => eventType)).toEqual(["question.opened"]);
});

it("drops pending events if authorization is turned off before a send", async () => {
  const { rerender, unmount } = render(<Harness enabled />);
  click("Open");
  rerender(<Harness enabled={false} />);
  await hide();
  unmount();
  await vi.advanceTimersByTimeAsync(60_000);
  expect(fetch).not.toHaveBeenCalled();
});

it("preserves recorder state across token refresh and drops pending events on a tenant switch", async () => {
  const { rerender } = render(<Harness enabled />);
  click("Open");
  rerender(
    <Harness enabled currentSession={{ ...session, accessToken: "test-refreshed-token" }} />,
  );
  click("Open");
  await hide();
  expect(fetch.mock.calls[0][1]?.headers).toMatchObject({
    Authorization: "Bearer test-refreshed-token",
  });
  expect(eventsIn(fetch.mock.calls[0][1])).toHaveLength(1);
  click("Answer");
  rerender(<Harness enabled tenantId="test-second-tenant" />);
  click("Open");
  await hide();
  expect(fetch).toHaveBeenCalledTimes(2);
  expect(fetch.mock.calls[1][1]?.headers).toMatchObject({ "X-Tenant-Id": "test-second-tenant" });
  expect(eventsIn(fetch.mock.calls[1][1]).map(({ eventType }) => eventType)).toEqual([
    "question.opened",
  ]);
});

it.each(["network", "HTTP 500"])(
  "keeps save and submit independent of %s telemetry failures",
  async (failure) => {
    const saveAnswer = vi.fn().mockResolvedValue(undefined);
    const submit = vi.fn().mockResolvedValue(undefined);
    let failRequest = () => {};
    fetch.mockImplementationOnce(
      () =>
        new Promise<Response>((resolve, reject) => {
          failRequest = () => {
            if (failure === "network") reject(new TypeError("test network failure"));
            else resolve(new Response(null, { status: 500 }));
          };
        }),
    );
    render(<Harness enabled saveAnswer={saveAnswer} submit={submit} />);
    click("Open");
    await hide();
    expect(fetch).toHaveBeenCalledTimes(1);

    click("Answer");
    click("Submit");
    expect(saveAnswer).toHaveBeenCalledExactlyOnceWith(attempt.attemptId, "A");
    expect(submit).toHaveBeenCalledExactlyOnceWith(attempt.attemptId);
    await expect(saveAnswer.mock.results[0].value).resolves.toBeUndefined();
    await expect(submit.mock.results[0].value).resolves.toBeUndefined();
    await act(() => failRequest());
    expect(screen.getByRole("button", { name: "Answer" })).toBeTruthy();
    expect(screen.getByRole("button", { name: "Submit" })).toBeTruthy();
    expect(screen.queryByRole("alert")).toBeNull();
    expect(saveAnswer).toHaveBeenCalledTimes(1);
    expect(submit).toHaveBeenCalledTimes(1);
  },
);
