export const CBT_TELEMETRY_SCHEMA_VERSION = 1;

export type CbtChoiceValue = string | readonly string[];

type QuestionPayload = { attemptId: string; questionId: string };
type TimedQuestionPayload = QuestionPayload & { elapsed: number };

type CbtEventPayloads = {
  "question.opened": QuestionPayload & { index: number; timestamp: string };
  "answer.selected": TimedQuestionPayload & { value: CbtChoiceValue | null };
  "answer.changed": TimedQuestionPayload & {
    from: CbtChoiceValue;
    to: CbtChoiceValue;
    remainingTime: number;
  };
  "question.flagged": TimedQuestionPayload & { flagged: boolean };
  "question.revisited": TimedQuestionPayload & { revisitCount: number };
  "question.skipped": TimedQuestionPayload;
};

export type CbtEventType = keyof CbtEventPayloads;

export type CbtEventData = {
  [Type in CbtEventType]: { eventType: Type; payload: CbtEventPayloads[Type] };
}[CbtEventType];

export type CbtTelemetryEvent = CbtEventData & {
  eventId: string;
  schemaVersion: typeof CBT_TELEMETRY_SCHEMA_VERSION;
  attemptId: string;
  questionId: string;
  occurredAt: string;
};
