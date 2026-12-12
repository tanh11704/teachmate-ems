import type { AnswerValue, StudentAttemptItem } from "./api";

export type AnswerDraft =
  | { kind: "choice"; selectedKey: string }
  | { kind: "trueFalse"; statements: Record<string, boolean> }
  | { kind: "text"; text: string };

export const QUESTION_LABELS: Record<StudentAttemptItem["type"], string> = {
  MULTIPLE_CHOICE: "Trắc nghiệm",
  TRUE_FALSE: "Đúng–Sai",
  SHORT_ANSWER: "Trả lời ngắn",
  ESSAY: "Tự luận",
};

export function draftFromAnswer(
  item: StudentAttemptItem,
  answer: unknown = item.answer,
): AnswerDraft | null {
  if (!answer || typeof answer !== "object") return null;
  if (
    item.type === "MULTIPLE_CHOICE" &&
    "selectedKey" in answer &&
    typeof answer.selectedKey === "string"
  ) {
    return { kind: "choice", selectedKey: answer.selectedKey };
  }
  if (
    item.type === "TRUE_FALSE" &&
    "statements" in answer &&
    answer.statements &&
    typeof answer.statements === "object"
  ) {
    const entries: [string, unknown][] = Object.entries(answer.statements);
    return {
      kind: "trueFalse",
      statements: Object.fromEntries(
        entries.filter((entry): entry is [string, boolean] => typeof entry[1] === "boolean"),
      ),
    };
  }
  if (item.type === "SHORT_ANSWER" && "text" in answer && typeof answer.text === "string") {
    return { kind: "text", text: answer.text };
  }
  return null;
}

export function toRequest(draft: AnswerDraft): AnswerValue {
  switch (draft.kind) {
    case "choice":
      return { selectedKey: draft.selectedKey };
    case "trueFalse":
      return { statements: draft.statements };
    case "text":
      return { text: draft.text };
  }
}

export function sameAnswer(first: AnswerDraft | null, second: AnswerDraft | null): boolean {
  if (!first || !second) return first === second;
  switch (first.kind) {
    case "choice":
      return second.kind === "choice" && first.selectedKey === second.selectedKey;
    case "text":
      return second.kind === "text" && first.text === second.text;
    case "trueFalse": {
      const entries = Object.entries(first.statements);
      return (
        second.kind === "trueFalse" &&
        entries.length === Object.keys(second.statements).length &&
        entries.every(([key, value]) => second.statements[key] === value)
      );
    }
  }
}

export function isAnswered(draft: AnswerDraft | null, item: StudentAttemptItem): boolean {
  switch (draft?.kind) {
    case "choice":
      return item.options.some((option) => option.itemKey === draft.selectedKey);
    case "trueFalse":
      return (
        item.options.length > 0 &&
        Object.keys(draft.statements).length === item.options.length &&
        item.options.every(({ itemKey }) => typeof draft.statements[itemKey] === "boolean")
      );
    case "text":
      return draft.text.length > 0;
    default:
      return false;
  }
}

export function sanitizeShortAnswer(raw: string, max: number): string {
  const allowed = raw.replace(/[^0-9,-]/g, "");
  const sign = allowed.startsWith("-") ? "-" : "";
  const [whole, ...decimals] = allowed.replace(/-/g, "").split(",");
  const number = decimals.length > 0 ? `${whole},${decimals.join("")}` : whole;
  return `${sign}${number}`.slice(0, max);
}
