import type { Question, QuestionConceptMapping, SaveQuestionInput } from "./api";
import type { ApiFieldError } from "@teachmate/api-client";

/** Labels belong to the editor draft and never enter the save payload. */
export type QuestionDraft = {
  input: SaveQuestionInput;
  concepts: Omit<QuestionConceptMapping, "primary">[];
};

export function conceptValidationMessage(draft: QuestionDraft, errors: ApiFieldError[]): string {
  const fallback = "Khái niệm không còn chọn được. Vui lòng kiểm tra và chọn lại.";
  return (
    [
      ...new Set(
        errors.map(({ field }) => {
          if (field === "/primaryConceptId")
            return "Khái niệm chính phải thuộc danh sách khái niệm đang chọn và còn dùng được.";
          if (field === "/concepts")
            return "Không thể lưu tag cũ cùng khái niệm trong chương trình. Hãy chọn lại khái niệm.";
          const index = /^\/conceptIds\/(0|[1-9]\d*)$/.exec(field)?.[1];
          const id = index === undefined ? undefined : draft.input.conceptIds?.[Number(index)];
          const name = id ? draft.concepts.find((item) => item.conceptId === id)?.name : null;
          return name ? `Khái niệm “${name}” không còn chọn được. Hãy gỡ hoặc chọn lại.` : fallback;
        }),
      ),
    ].join(" ") || fallback
  );
}

export function conceptSelectionText(
  input: SaveQuestionInput,
  concepts: QuestionDraft["concepts"],
): string {
  return (
    (input.conceptIds ?? [])
      .map(
        (id) =>
          `${concepts.find((item) => item.conceptId === id)?.name ?? "Khái niệm không còn hiển thị"}${id === input.primaryConceptId ? " (chính)" : ""}`,
      )
      .join(", ") || "Chưa chọn khái niệm"
  );
}

export function questionInput(question: Question): SaveQuestionInput {
  return {
    content: question.content,
    type: question.type,
    answerItems: question.answerItems ?? [],
    shortAnswer: question.shortAnswer,
    shortAnswerMaxLength: question.shortAnswerMaxLength,
    gradingGuide: question.gradingGuide,
    subject: question.subject,
    expectedTimeSeconds: question.expectedTimeSeconds,
    cognitiveLevel: question.cognitiveLevel,
    visibility: question.visibility,
    concepts: [],
    conceptIds: (question.conceptMappings ?? []).map((item) => item.conceptId),
    primaryConceptId:
      (question.conceptMappings ?? []).find((item) => item.primary)?.conceptId ?? null,
    source: question.source ?? "",
    sourceDocument: question.sourceDocument ?? "",
    sourceVersion: question.sourceVersion ?? "",
    sourceExam: question.sourceExam ?? "",
    importBatch: question.importBatch ?? "",
    sourcePage: question.sourcePage,
    expectedVersion: question.version,
  };
}

export function sameQuestionInput(left: SaveQuestionInput, right: SaveQuestionInput): boolean {
  return (
    (Object.keys(left) as (keyof SaveQuestionInput)[])
      .filter(
        (key) => key !== "expectedVersion" && key !== "conceptIds" && key !== "primaryConceptId",
      )
      .every((key) => JSON.stringify(left[key]) === JSON.stringify(right[key])) &&
    sameConceptSelection(left, right)
  );
}

function sameConceptSelection(left: SaveQuestionInput, right: SaveQuestionInput): boolean {
  const leftIds = new Set(left.conceptIds ?? []);
  const rightIds = new Set(right.conceptIds ?? []);
  return (
    (left.primaryConceptId ?? null) === (right.primaryConceptId ?? null) &&
    leftIds.size === rightIds.size &&
    [...leftIds].every((id) => rightIds.has(id))
  );
}

const answerKeys = [
  "type",
  "answerItems",
  "shortAnswer",
  "shortAnswerMaxLength",
  "gradingGuide",
] as const;
const conceptKeys = ["conceptIds", "primaryConceptId"] as const;
export type QuestionEditKey =
  | Exclude<
      keyof SaveQuestionInput,
      | (typeof answerKeys)[number]
      | "expectedVersion"
      | "concepts"
      | "conceptIds"
      | "primaryConceptId"
    >
  | "answerConfiguration"
  | "conceptSelection";

export function questionEditKeys(input: SaveQuestionInput): QuestionEditKey[] {
  return [
    "answerConfiguration",
    "conceptSelection",
    ...(Object.keys(input) as (keyof SaveQuestionInput)[]).filter(
      (key): key is Exclude<QuestionEditKey, "answerConfiguration" | "conceptSelection"> =>
        key !== "expectedVersion" &&
        key !== "concepts" &&
        key !== "conceptIds" &&
        key !== "primaryConceptId" &&
        !answerKeys.some((answerKey) => answerKey === key),
    ),
  ];
}

export function questionFieldChanged(
  base: SaveQuestionInput,
  input: SaveQuestionInput,
  key: QuestionEditKey,
): boolean {
  if (key === "conceptSelection") return !sameConceptSelection(base, input);
  if (key === "answerConfiguration") {
    return answerKeys.some((field) => JSON.stringify(base[field]) !== JSON.stringify(input[field]));
  }
  return JSON.stringify(base[key]) !== JSON.stringify(input[key]);
}

/** Keep remote fields unless edited locally; answer configuration and concept selection are atomic. */
export function mergeQuestionInput(
  base: SaveQuestionInput,
  draft: SaveQuestionInput,
  latest: SaveQuestionInput,
): SaveQuestionInput {
  const merged = { ...latest };
  for (const key of questionEditKeys(base)) {
    if (!questionFieldChanged(base, draft, key)) continue;
    if (key === "answerConfiguration" || key === "conceptSelection") {
      for (const field of key === "answerConfiguration" ? answerKeys : conceptKeys)
        Object.assign(merged, { [field]: draft[field] });
    } else {
      Object.assign(merged, { [key]: draft[key] });
    }
  }
  return merged;
}
