import type { BlueprintLevel } from "./api";

type Option = { optionId: string; content: string };
type Flag =
  | "SMALL_SAMPLE"
  | "EXTREME_SCORES"
  | "NO_REST_ITEMS"
  | "SMALL_DISCRIMINATION_SAMPLE"
  | "NO_SCORE_VARIATION";

export type ItemAnalysisItem = {
  question: { questionId: string; questionVersion: number; content: string };
  sampleSize: number;
  discriminationSampleSize: number;
  correctRate: number | null;
  discrimination: number | null;
  confidence: "INSUFFICIENT_DATA" | "LIMITED" | "SUFFICIENT_SAMPLE";
  flags: Flag[];
  distribution: {
    choices: { option: Option; count: number }[];
    statements: { option: Option; trueCount: number; falseCount: number; omittedCount: number }[];
    omittedCount: number | null;
    unknownCount: number | null;
  } | null;
};

export type ItemAnalysisReport = {
  assessmentId: string;
  publicationId: string;
  revisionNumber: number;
  title: string;
} & (
  | { dataSourceStatus: "NOT_CONNECTED"; statistics: null; blueprintCoverage: null }
  | {
      dataSourceStatus: "CONNECTED";
      statistics: { attemptSampleSize: number; items: ItemAnalysisItem[] };
      blueprintCoverage: {
        blueprintVersion: number;
        cells: {
          position: number;
          conceptLabel: string | null;
          cognitiveLevel: BlueprintLevel;
          requestedCount: number;
          publishedCount: number;
        }[];
      } | null;
    }
);

export const itemAnalysisPath = (assessmentId: string, publicationId: string) =>
  `/assessments/${encodeURIComponent(assessmentId)}/publications/${encodeURIComponent(publicationId)}/item-analysis`;

export const confidenceLabels: Record<ItemAnalysisItem["confidence"], string> = {
  INSUFFICIENT_DATA: "Chưa đủ mẫu",
  LIMITED: "Độ tin cậy hạn chế",
  SUFFICIENT_SAMPLE: "Đủ mẫu quan sát",
};

export const flagLabels: Record<Flag, string> = {
  SMALL_SAMPLE: "Cỡ mẫu nhỏ",
  EXTREME_SCORES: "Kết quả cực đoan: không có câu đúng hoặc tất cả đều đúng.",
  NO_REST_ITEMS: "Đề chỉ có một câu nên không tính được độ phân biệt.",
  SMALL_DISCRIMINATION_SAMPLE: "Quá ít lượt đủ điểm từng câu để tính độ phân biệt.",
  NO_SCORE_VARIATION: "Điểm câu hỏi hoặc điểm phần còn lại không có độ biến thiên.",
};
