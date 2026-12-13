import type {
  StudentTwinEvidenceQuality,
  StudentTwinEvidenceSource,
  StudentTwinMaturity,
} from "./api";

export const maturityLabels = {
  NEW: { label: "Chưa có bằng chứng", classes: "border-line bg-app text-muted" },
  INSUFFICIENT_DATA: { label: "Thiếu bằng chứng", classes: "border-line bg-app text-muted" },
  EMERGING: { label: "Đang hình thành", classes: "border-brand/20 bg-brand-soft text-ink" },
  ESTABLISHED: { label: "Đủ bằng chứng", classes: "border-success/30 bg-success/10 text-ink" },
} satisfies Record<StudentTwinMaturity, { label: string; classes: string }>;

export const sourceLabels = {
  QUIZ: "Bài kiểm tra ngắn",
  HOMEWORK: "Bài tập về nhà",
  MOCK: "Thi thử",
  DIAGNOSTIC: "Kiểm tra bổ sung",
  DRILL: "Luyện tập",
} satisfies Record<StudentTwinEvidenceSource, string>;

export const qualityLabels = {
  VALID: { label: "Hợp lệ", classes: "border-success/30 bg-success/10 text-ink" },
  PENDING_MANUAL_REVIEW: {
    label: "Chờ chấm tay",
    classes: "border-attention/50 bg-attention/20 text-ink",
  },
} satisfies Record<StudentTwinEvidenceQuality, { label: string; classes: string }>;

const scoreFormatter = new Intl.NumberFormat("vi-VN", { maximumFractionDigits: 2 });
const masteryFormatter = new Intl.NumberFormat("vi-VN", {
  style: "percent",
  maximumFractionDigits: 2,
});

export const points = (value: number) => scoreFormatter.format(value);
export const masteryPercent = (value: number) => masteryFormatter.format(value);
