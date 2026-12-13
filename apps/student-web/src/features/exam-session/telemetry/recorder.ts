import type { StudentAttempt } from "../api";
import {
  CBT_TELEMETRY_SCHEMA_VERSION,
  type CbtChoiceValue,
  type CbtEventData,
  type CbtTelemetryEvent,
} from "./events";

type AnswerInput = CbtChoiceValue | null;
type Statements = Readonly<Record<string, boolean>>;

export type CbtTelemetryRecorder = {
  openQuestion: (questionId: string) => void;
  answer: (questionId: string, value: AnswerInput, statements?: Statements) => void;
  toggleFlag: (questionId: string, flagged: boolean) => void;
  leaveQuestion: (questionId: string) => void;
};

type RecorderOptions = {
  attempt: Pick<StudentAttempt, "attemptId" | "deadline" | "serverTime" | "items" | "review">;
  emit: (event: CbtTelemetryEvent) => void;
  now?: () => number;
  monotonic?: () => number;
  newId?: () => string;
};

type QuestionState = {
  position: number;
  freeText: boolean;
  optionKeys: Set<string>;
  answer: CbtChoiceValue | true | null;
  statements?: Statements;
  flagged: boolean;
  views: number;
};

function normalizeChoice(value: AnswerInput, keys: Set<string>): CbtChoiceValue | null | undefined {
  if (value === null) return null;
  const selected = typeof value === "string" ? [value] : value;
  if (selected.some((key) => !keys.has(key))) return undefined;
  const sorted = [...new Set(selected)].sort();
  if (sorted.length === 0) return null;
  return sorted.length === 1 ? sorted[0] : sorted;
}

function sameChoice(left: CbtChoiceValue, right: CbtChoiceValue): boolean {
  return (
    left === right ||
    (typeof left !== "string" &&
      typeof right !== "string" &&
      left.length === right.length &&
      left.every((key, index) => key === right[index]))
  );
}

export function createCbtTelemetryRecorder({
  attempt,
  emit,
  now = Date.now,
  monotonic = () => performance.now(),
  newId = () => crypto.randomUUID(),
}: RecorderOptions): CbtTelemetryRecorder {
  const { attemptId } = attempt;
  const remainingAtLoad = Date.parse(attempt.deadline) - Date.parse(attempt.serverTime);
  const loadedAt = monotonic();
  const questions = new Map<string, QuestionState>();
  const flagged = new Set(attempt.review?.flaggedQuestionIds);
  for (const item of attempt.items) {
    const freeText = item.type === "SHORT_ANSWER" || item.type === "ESSAY";
    const optionKeys = new Set(item.options.map(({ itemKey }) => itemKey));
    const saved = item.answer;
    const statements =
      item.type === "TRUE_FALSE" && saved && "statements" in saved ? saved.statements : undefined;
    let answer: QuestionState["answer"] = null;
    if (freeText && saved && "text" in saved && typeof saved.text === "string") {
      answer = saved.text.trim() ? true : null;
    } else if (
      item.type === "MULTIPLE_CHOICE" &&
      saved &&
      "selectedKey" in saved &&
      typeof saved.selectedKey === "string"
    ) {
      answer = normalizeChoice(saved.selectedKey, optionKeys) ?? null;
    } else if (item.type === "TRUE_FALSE" && statements) {
      answer = normalizeChoice(Object.keys(statements), optionKeys) ?? null;
    }
    questions.set(item.questionId, {
      position: item.position,
      freeText,
      optionKeys,
      answer,
      statements,
      flagged: flagged.has(item.questionId),
      views: 0,
    });
  }

  let currentView: { questionId: string; openedAt: number } | undefined;

  function publish(data: CbtEventData, timestamp?: string) {
    try {
      emit({
        ...data,
        eventId: newId(),
        schemaVersion: CBT_TELEMETRY_SCHEMA_VERSION,
        attemptId,
        questionId: data.payload.questionId,
        occurredAt: timestamp ?? new Date(now()).toISOString(),
      });
    } catch {
      // Telemetry failures are isolated from the action that generated the event.
    }
  }

  function elapsed(questionId: string, at: number) {
    return currentView?.questionId === questionId ? Math.max(0, at - currentView.openedAt) : 0;
  }

  function leaveCurrent(at: number) {
    if (!currentView) return;
    const { questionId } = currentView;
    const duration = elapsed(questionId, at);
    currentView = undefined;
    if (questions.get(questionId)?.answer === null) {
      publish({
        eventType: "question.skipped",
        payload: { attemptId, questionId, elapsed: duration },
      });
    }
  }

  function forQuestion<Args extends unknown[]>(
    action: (questionId: string, question: QuestionState, ...args: Args) => void,
  ) {
    return (questionId: string, ...args: Args) => {
      try {
        const question = questions.get(questionId);
        if (question) action(questionId, question, ...args);
      } catch {
        // Capture is best effort.
      }
    };
  }

  return {
    openQuestion: forQuestion((questionId, question) => {
      if (currentView?.questionId === questionId) return;
      const at = monotonic();
      leaveCurrent(at);
      currentView = { questionId, openedAt: at };
      const revisitCount = question.views++;
      const timestamp = new Date(now()).toISOString();
      publish(
        {
          eventType: "question.opened",
          payload: { attemptId, questionId, index: question.position, timestamp },
        },
        timestamp,
      );
      if (revisitCount > 0) {
        publish(
          {
            eventType: "question.revisited",
            payload: { attemptId, questionId, revisitCount, elapsed: 0 },
          },
          timestamp,
        );
      }
    }),

    answer: forQuestion((questionId, question, value: AnswerInput, statements?: Statements) => {
      const previous = question.answer;
      const at = monotonic();
      const payload = { attemptId, questionId, elapsed: elapsed(questionId, at) };

      if (question.freeText) {
        const hasAnswer = typeof value === "string" && value.trim().length > 0;
        question.answer = hasAnswer ? true : null;
        if (hasAnswer && previous === null) {
          publish({ eventType: "answer.selected", payload: { ...payload, value: null } });
        }
        return;
      }

      const choice = normalizeChoice(value, question.optionKeys);
      if (choice === undefined) return;
      // A true/false flip can keep the same keys. Use the booleans only for local comparison.
      const previousStatements = question.statements;
      const statementChanged =
        statements &&
        previousStatements &&
        Object.entries(statements).some(([key, value]) => previousStatements[key] !== value);
      question.statements = statements && { ...statements };
      question.answer = choice;
      if (choice === null) return;
      if (previous === null) {
        publish({ eventType: "answer.selected", payload: { ...payload, value: choice } });
      } else if (previous !== true && (statementChanged || !sameChoice(previous, choice))) {
        publish({
          eventType: "answer.changed",
          payload: {
            ...payload,
            from: previous,
            to: choice,
            remainingTime: Math.max(0, remainingAtLoad - (at - loadedAt)) / 1000,
          },
        });
      }
    }),

    toggleFlag: forQuestion((questionId, question, flagged: boolean) => {
      if (question.flagged === flagged) return;
      question.flagged = flagged;
      publish({
        eventType: "question.flagged",
        payload: { attemptId, questionId, flagged, elapsed: elapsed(questionId, monotonic()) },
      });
    }),

    leaveQuestion: forQuestion((questionId) => {
      if (currentView?.questionId === questionId) leaveCurrent(monotonic());
    }),
  };
}
