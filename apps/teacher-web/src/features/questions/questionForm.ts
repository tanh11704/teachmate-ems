import type { Question, QuestionConceptMapping, SaveQuestionInput } from "./api";

/** Labels belong to the editor draft and never enter the save payload. */
export type QuestionDraft = {
  input: SaveQuestionInput;
  concepts: Omit<QuestionConceptMapping, "primary">[];
};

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
  return (Object.keys(left) as (keyof SaveQuestionInput)[])
    .filter((key) => key !== "expectedVersion")
    .every((key) => JSON.stringify(left[key]) === JSON.stringify(right[key]));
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
      (typeof answerKeys)[number] | "expectedVersion" | "conceptIds" | "primaryConceptId"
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
  if (key === "answerConfiguration" || key === "conceptSelection") {
    return (key === "answerConfiguration" ? answerKeys : conceptKeys).some(
      (field) => JSON.stringify(base[field]) !== JSON.stringify(input[field]),
    );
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
