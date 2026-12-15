// Adaptive practice demo (thesis defence): talks to the local ai-service demo API, not to core-service.
export type PracticeItem = {
  id: string;
  topicId: number;
  topic: string;
  level: "easy" | "medium" | "hard";
  b: number;
  stem: string;
  options: string[];
};

export type PracticeAnswer = {
  itemId: string;
  choice: number;
  seconds: number | null;
  confidence: number | null;
};

export type TopicMastery = {
  topicId: number;
  topic: string;
  theta: number;
  thetaSd: number;
  masteryPct: number;
  nAnswered: number;
  weakProb: number | null;
};

export type PracticeStep = {
  nextItem: PracticeItem | null;
  done: boolean;
  graded: { itemId: string; correct: boolean; answer: number }[];
  pNext: number | null;
  pNextSource: string | null;
  pNextBakt: number | null;
  pNextIrt: number | null;
  mastery: TopicMastery[];
  trajectory: number[][];
  selection: { method: string; score: number } | null;
  tau: number;
  bankVersion: string;
  /** "level" (3 dễ/vừa/khó values) or "calibrated-<source>" (IRT calibration of the bank). */
  difficultySource?: string;
  model: { name: string; use: string; nextModel: string; masteryModel: string };
};

export const practiceDemoUrl = import.meta.env.VITE_BAKT_DEMO_URL ?? "http://127.0.0.1:8765";

export async function fetchPracticeStep(
  responses: PracticeAnswer[],
  maxItems: number,
  signal?: AbortSignal,
): Promise<PracticeStep> {
  const res = await fetch(`${practiceDemoUrl}/internal/v1/bakt-demo/practice:next`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ responses, maxItems }),
    signal,
  });
  if (!res.ok) {
    const body = (await res.json().catch(() => null)) as { code?: string; message?: string } | null;
    throw new Error(body?.message ?? body?.code ?? `HTTP ${res.status}`);
  }
  return (await res.json()) as PracticeStep;
}
