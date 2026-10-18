import type { AssessmentPolicy, PolicyPreview, PolicyWarning } from "./api";

export const releaseModeLabels: Record<AssessmentPolicy["feedbackReleaseMode"], string> = {
  AFTER_WINDOW_CLOSE: "Sau khi đóng đề và chấm xong",
  AFTER_FINAL_SUBMISSION: "Sau khi nộp bài cuối và chấm xong",
  MANUAL_RELEASE: "Khi giáo viên công bố",
};

export const detailLevelLabels: Record<AssessmentPolicy["feedbackDetailLevel"], string> = {
  SCORE_ONLY: "Chỉ điểm",
  SCORE_AND_CORRECTNESS: "Điểm và đúng/sai từng câu",
  FULL_EXPLANATION: "Điểm, đúng/sai và giải thích",
};

export const availabilityLabels: Record<PolicyPreview["availabilityStatus"], string> = {
  NOT_OPEN_YET: "Đề chưa mở",
  OPEN: "Đề đang mở",
  CLOSED: "Đề đã đóng",
};

export const warningLabels: Record<PolicyWarning, string> = {
  WINDOW_ALREADY_CLOSED: "Giờ đóng đề đã qua. Có thể lưu nháp nhưng sẽ không phát hành được.",
  DURATION_EXCEEDS_WINDOW:
    "Thời gian làm bài dài hơn khung giờ mở đề; mọi bài làm sẽ bị cắt tại giờ đóng đề.",
  EARLY_FEEDBACK_WITH_RETAKES:
    "Đề còn nhiều lượt làm: phản hồi sớm có thể giúp học sinh ở lượt sau.",
};
