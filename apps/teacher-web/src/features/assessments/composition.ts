import type { AssessmentItem } from "./api";
import type { Question } from "../questions/api";
export function moveItem(list: AssessmentItem[], index: number, delta: number) {
  const target = index + delta;
  if (index < 0 || index >= list.length || target < 0 || target >= list.length) return list;
  const next = [...list];
  [next[index], next[target]] = [next[target], next[index]];
  return next;
}
export function addItem(
  list: AssessmentItem[],
  question: Question,
  defaultPoints = 1,
): AssessmentItem[] {
  if (list.some((item) => item.questionId === question.id) || list.length >= 200) return list;
  return [
    ...list,
    {
      questionId: question.id,
      questionVersion: question.version,
      latestQuestionVersion: question.version,
      points: defaultPoints,
      position: list.length + 1,
      eligibility: "ELIGIBLE",
      question: {
        content: question.content,
        type: question.type,
        options: question.answerItems.map(({ itemKey, content }) => ({ itemKey, content })),
        shortAnswerMaxLength: question.shortAnswerMaxLength,
        subject: question.subject,
        cognitiveLevel: question.cognitiveLevel,
        expectedTimeSeconds: question.expectedTimeSeconds,
        concepts: question.concepts,
      },
    },
  ];
}
export function removeItem(list: AssessmentItem[], index: number) {
  return list.filter((_, i) => i !== index);
}
export function compositionTotals(list: AssessmentItem[]) {
  return {
    itemCount: list.length,
    totalPoints:
      Math.round(
        list.reduce((sum, item) => sum + (Number.isFinite(item.points) ? item.points : 0), 0) * 100,
      ) / 100,
    totalExpectedTimeSeconds: list.reduce(
      (sum, item) => sum + (item.question?.expectedTimeSeconds ?? 0),
      0,
    ),
  };
}
