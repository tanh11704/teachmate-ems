import { ApiError, requestApi } from "@teachmate/api-client";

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

export async function fetchPracticeStep(
  responses: PracticeAnswer[],
  maxItems: number,
  accessToken?: string,
): Promise<PracticeStep> {
  const hosted = import.meta.env.PROD;
  const baseUrl = hosted ? "" : (import.meta.env.VITE_BAKT_DEMO_URL ?? "http://127.0.0.1:8765");
  const prefix = hosted ? "/api/v1" : "/internal/v1";
  const headers = new Headers({ "Content-Type": "application/json" });
  if (hosted) {
    if (!accessToken) throw new Error("Vui lòng đăng nhập để luyện tập.");
    headers.set("Authorization", `Bearer ${accessToken}`);
  }
  try {
    return await requestApi<PracticeStep>(baseUrl, `${prefix}/bakt-demo/practice:next`, {
      method: "POST",
      headers,
      body: JSON.stringify({ responses, maxItems }),
      credentials: "omit",
      redirect: "error",
    });
  } catch (error) {
    if (!(error instanceof ApiError)) throw error;
    if (error.status === 401)
      throw new Error("Phiên đăng nhập đã hết hiệu lực. Vui lòng đăng nhập lại.");
    if (error.status === 403) throw new Error("Tài khoản chưa có quyền luyện tập.");
    if (error.status === 422) {
      const message = error.problem.message;
      throw new Error(typeof message === "string" ? message : "Dữ liệu luyện tập không hợp lệ.");
    }
    if (error.status >= 500) throw new Error("Dịch vụ luyện tập chưa sẵn sàng. Vui lòng thử lại.");
    throw error;
  }
}
