import { expect, it, vi } from "vitest";
import type { StudentAttemptItem } from "../api";
import type { CbtTelemetryEvent } from "./events";
import { createCbtTelemetryRecorder } from "./recorder";

function item(questionId: string, type: StudentAttemptItem["type"], position: number) {
  return {
    questionId,
    type,
    position,
    content: "test question",
    options: ["A", "B", "C"].map((itemKey) => ({ itemKey, content: "test option" })),
    expectedTimeSeconds: 60,
  };
}

const attempt = {
  attemptId: "test-attempt",
  serverTime: "2026-12-04T09:35:00Z",
  deadline: "2026-12-04T10:00:00Z",
  items: [
    item("q1", "MULTIPLE_CHOICE", 2),
    item("q2", "TRUE_FALSE", 1),
    item("q-essay", "ESSAY", 3),
    item("q-short", "SHORT_ANSWER", 4),
  ],
  accessToken: "test-secret-token",
  email: "test-student@example.invalid",
  studentId: "test-student-identifier",
};

function setup() {
  const events: CbtTelemetryEvent[] = [];
  let id = 0;
  const now = vi.fn(() => Date.parse("2099-01-01T12:00:00Z"));
  const monotonic = vi.fn(() => 900);
  const recorder = createCbtTelemetryRecorder({
    attempt,
    emit: (event) => events.push(event),
    now,
    monotonic,
    newId: () => `00000000-0000-4000-8000-${String(++id).padStart(12, "0")}`,
  });
  return { recorder, events, now, monotonic };
}

it("adds metadata to all six event types and uses the server clock for remaining time", () => {
  const { recorder, events, now, monotonic } = setup();
  recorder.openQuestion("q1");
  monotonic.mockReturnValue(1400);
  recorder.answer("q1", "A");
  now.mockReturnValue(Date.parse("2001-01-01T00:00:00Z"));
  monotonic.mockReturnValue(2900);
  recorder.answer("q1", "B");
  recorder.toggleFlag("q1", true);
  recorder.leaveQuestion("q1");
  recorder.openQuestion("q1");
  recorder.openQuestion("q2");
  monotonic.mockReturnValue(4100);
  recorder.leaveQuestion("q2");

  expect(events.map(({ eventType }) => eventType)).toEqual([
    "question.opened",
    "answer.selected",
    "answer.changed",
    "question.flagged",
    "question.opened",
    "question.revisited",
    "question.opened",
    "question.skipped",
  ]);
  expect(events[0].payload).toMatchObject({ index: 2, timestamp: events[0].occurredAt });
  expect(events[1].payload).toMatchObject({ value: "A", elapsed: 500 });
  expect(events[2].payload).toMatchObject({
    from: "A",
    to: "B",
    elapsed: 2000,
    remainingTime: 1498,
  });
  expect(events[7].payload).toMatchObject({ elapsed: 1200 });
  expect(new Set(events.map(({ eventId }) => eventId)).size).toBe(events.length);
  for (const [index, event] of events.entries()) {
    expect(event.eventId).toMatch(
      /^[\da-f]{8}-[\da-f]{4}-4[\da-f]{3}-[89ab][\da-f]{3}-[\da-f]{12}$/,
    );
    expect(event.schemaVersion).toBe(1);
    expect(event.attemptId).toBe(attempt.attemptId);
    expect(event.questionId).toBe(index < 6 ? "q1" : "q2");
    expect(event.occurredAt).toBe(
      index < 2 ? "2099-01-01T12:00:00.000Z" : "2001-01-01T00:00:00.000Z",
    );
  }
  const json = JSON.stringify(events);
  for (const forbidden of [attempt.accessToken, attempt.email, attempt.studentId]) {
    expect(json).not.toContain(forbidden);
  }
});

it("skips every unanswered visit and counts reopens after the question has been left", () => {
  const { recorder, events, monotonic } = setup();
  recorder.openQuestion("q1");
  recorder.openQuestion("q1");
  monotonic.mockReturnValue(1000);
  recorder.leaveQuestion("q1");
  recorder.leaveQuestion("q1");
  recorder.openQuestion("q1");
  monotonic.mockReturnValue(1500);
  recorder.leaveQuestion("q1");
  recorder.openQuestion("q1");

  expect(events.map(({ eventType }) => eventType)).toEqual([
    "question.opened",
    "question.skipped",
    "question.opened",
    "question.revisited",
    "question.skipped",
    "question.opened",
    "question.revisited",
  ]);
  expect(events[1].payload).toMatchObject({ elapsed: 100 });
  expect(events[4].payload).toMatchObject({ elapsed: 500 });
  expect(events[3].payload).toMatchObject({ revisitCount: 1, elapsed: 0 });
  expect(events[6].payload).toMatchObject({ revisitCount: 2 });
});

it("leaves the previous question before opening a new one, and records both flag states once", () => {
  const { recorder, events } = setup();
  recorder.openQuestion("q1");
  recorder.openQuestion("q2");
  recorder.toggleFlag("q1", true);
  recorder.toggleFlag("q1", false);
  recorder.toggleFlag("q1", false);
  expect(events.map(({ eventType }) => eventType)).toEqual([
    "question.opened",
    "question.skipped",
    "question.opened",
    "question.flagged",
    "question.flagged",
  ]);
  expect(events[1].questionId).toBe("q1");
  expect(events[3].payload).toMatchObject({ flagged: true });
  expect(events[4].payload).toMatchObject({ flagged: false });
});

it.each(["q1", "q2"])(
  "accepts only snapshot item keys and sorts multi-choice values for %s",
  (id) => {
    const { recorder, events } = setup();
    recorder.openQuestion(id);
    recorder.answer(id, ["B", "A"]);
    recorder.answer(id, ["A", "B", "B"]);
    recorder.answer(id, ["B", "invalid@example.invalid"]);
    recorder.answer(id, "C");
    recorder.leaveQuestion(id);

    expect(events.map(({ eventType }) => eventType)).toEqual([
      "question.opened",
      "answer.selected",
      "answer.changed",
    ]);
    expect(events[1].payload).toMatchObject({ value: ["A", "B"] });
    expect(events[2].payload).toMatchObject({ from: ["A", "B"], to: "C" });
    expect(JSON.stringify(events)).not.toContain("invalid@example.invalid");
  },
);

it.each(["q-essay", "q-short"])("records only transitions from empty to answered for %s", (id) => {
  const { recorder, events } = setup();
  const first = "Tôi tên là An";
  const edited = "Bản sửa có thông tin riêng";
  recorder.openQuestion(id);
  recorder.answer(id, " ");
  recorder.answer(id, first);
  recorder.answer(id, edited);
  recorder.leaveQuestion(id);
  recorder.openQuestion(id);
  recorder.answer(id, "");
  recorder.leaveQuestion(id);
  recorder.openQuestion(id);
  recorder.answer(id, edited);

  const answers = events.filter(({ eventType }) => eventType.startsWith("answer."));
  expect(answers.map(({ eventType }) => eventType)).toEqual(["answer.selected", "answer.selected"]);
  for (const event of answers) {
    expect(event.payload).toEqual({
      attemptId: attempt.attemptId,
      questionId: id,
      elapsed: 0,
      value: null,
    });
  }
  expect(events.filter(({ eventType }) => eventType === "question.skipped")).toHaveLength(1);
  expect(JSON.stringify(events)).not.toContain(first);
  expect(JSON.stringify(events)).not.toContain(edited);
});

it("detects a true/false flip on an unchanged set of keys without sending the booleans", () => {
  const { recorder, events } = setup();
  recorder.openQuestion("q2");
  recorder.answer("q2", ["B", "A"], { B: false, A: true });
  recorder.answer("q2", ["A", "B"], { A: true, B: false });
  recorder.answer("q2", ["A", "B"], { A: false, B: false });

  expect(events.map(({ eventType }) => eventType)).toEqual([
    "question.opened",
    "answer.selected",
    "answer.changed",
  ]);
  expect(events[2].payload).toEqual({
    attemptId: attempt.attemptId,
    questionId: "q2",
    elapsed: 0,
    remainingTime: 1500,
    from: ["A", "B"],
    to: ["A", "B"],
  });
});

it("ignores unknown questions and isolates failures in the event sink", () => {
  const emit = vi.fn(() => {
    throw new Error("test failure");
  });
  const recorder = createCbtTelemetryRecorder({ attempt, emit });
  recorder.openQuestion("unknown");
  recorder.answer("unknown", "A");
  recorder.leaveQuestion("unknown");
  recorder.toggleFlag("unknown", true);
  expect(emit).not.toHaveBeenCalled();
  expect(() => recorder.openQuestion("q1")).not.toThrow();
  expect(() => recorder.openQuestion("q2")).not.toThrow();
  expect(emit).toHaveBeenCalledTimes(3);
});
