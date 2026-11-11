import type { Question, SaveQuestionInput } from "./api";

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
    concepts: question.concepts,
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
// Mapping is excluded until form integration in 4B replaces it with one atomic group.
export type QuestionEditKey =
  | Exclude<
      keyof SaveQuestionInput,
      (typeof answerKeys)[number] | "expectedVersion" | "conceptIds" | "primaryConceptId"
    >
  | "answerConfiguration";

export function questionEditKeys(input: SaveQuestionInput): QuestionEditKey[] {
  return [
    "answerConfiguration",
    ...(Object.keys(input) as (keyof SaveQuestionInput)[]).filter(
      (key): key is Exclude<QuestionEditKey, "answerConfiguration"> =>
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
  return key === "answerConfiguration"
    ? answerKeys.some(
        (answerKey) => JSON.stringify(base[answerKey]) !== JSON.stringify(input[answerKey]),
      )
    : JSON.stringify(base[key]) !== JSON.stringify(input[key]);
}

/** Keep remotely changed fields unless the teacher edited them; answer configuration is atomic. */
export function mergeQuestionInput(
  base: SaveQuestionInput,
  draft: SaveQuestionInput,
  latest: SaveQuestionInput,
): SaveQuestionInput {
  const merged = { ...latest };
  for (const key of questionEditKeys(base)) {
    if (!questionFieldChanged(base, draft, key)) continue;
    if (key === "answerConfiguration") {
      for (const answerKey of answerKeys) Object.assign(merged, { [answerKey]: draft[answerKey] });
    } else {
      Object.assign(merged, { [key]: draft[key] });
    }
  }
  return merged;
}
