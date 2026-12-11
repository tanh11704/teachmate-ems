import type { SaveAnswerRequest, StudentAttemptItem } from "./api";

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

export function draftFromAnswer(item: StudentAttemptItem): AnswerDraft | null {
  const answer = item.answer;
  if (!answer) return null;
  if (item.type === "MULTIPLE_CHOICE" && "selectedKey" in answer) {
    return { kind: "choice", selectedKey: answer.selectedKey };
  }
  if (item.type === "TRUE_FALSE" && "statements" in answer) {
    return { kind: "trueFalse", statements: answer.statements };
  }
  if (item.type === "SHORT_ANSWER" && "text" in answer) {
    return { kind: "text", text: answer.text };
  }
  return null;
}

export function toRequest(draft: AnswerDraft): SaveAnswerRequest {
  switch (draft.kind) {
    case "choice":
      return { selectedKey: draft.selectedKey };
    case "trueFalse":
      return { statements: draft.statements };
    case "text":
      return { text: draft.text };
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
