import type {
  AssessmentPolicy,
  AssessmentType,
  PolicyPreview,
  PolicyWarning,
  RepetitionMode,
} from "./api";

export const releaseModeLabels: Record<AssessmentPolicy["feedbackReleaseMode"], string> = {
  AFTER_WINDOW_CLOSE: "Sau khi đóng đề và chấm xong",
  AFTER_FINAL_SUBMISSION: "Sau khi nộp bài cuối và chấm xong",
  MANUAL_RELEASE: "Khi giáo viên công bố",
};

export const detailLevelLabels: Record<AssessmentPolicy["feedbackDetailLevel"], string> = {
  SCORE_ONLY: "Chỉ điểm",
  SCORE_AND_CORRECTNESS: "Điểm và đúng/sai từng câu",
  FULL_EXPLANATION: "Điểm, đúng/sai và đáp án đúng",
};

export const availabilityLabels: Record<PolicyPreview["availabilityStatus"], string> = {
  NOT_OPEN_YET: "Đề chưa mở",
  OPEN: "Đề đang mở",
  CLOSED: "Đề đã đóng",
};

export const warningLabels: Record<PolicyWarning, string> = {
  UNSEEN_ONLY_MAY_REDUCE_COVERAGE:
    "Chỉ dùng câu chưa gặp có thể làm đề thiếu câu. Hệ thống báo thiếu hụt, không tự dùng câu đã gặp.",
  PREVIOUSLY_INCORRECT_NEEDS_HISTORY:
    "Chỉ dùng câu có kết quả chấm gần nhất là sai. Học sinh chưa có lịch sử sẽ không có câu; hệ thống báo thiếu hụt.",
  MIXED_RATIO_MAY_REDUCE_COVERAGE:
    "Nếu một nhóm thiếu, hệ thống có thể bù từ nhóm hợp lệ còn lại và thông báo tỷ lệ đã đổi cho giáo viên. Nếu vẫn thiếu, hệ thống báo thiếu hụt.",
  WINDOW_ALREADY_CLOSED: "Giờ đóng đề đã qua. Có thể lưu nháp nhưng sẽ không phát hành được.",
  DURATION_EXCEEDS_WINDOW:
    "Thời gian làm bài dài hơn khung giờ mở đề; mọi bài làm sẽ bị cắt tại giờ đóng đề.",
  EARLY_FEEDBACK_WITH_RETAKES:
    "Đề còn nhiều lượt làm: phản hồi sớm có thể giúp học sinh ở lượt sau.",
};

export const typeLabels: Record<AssessmentType, string> = {
  QUIZ: "Quiz",
  HOMEWORK: "Bài tập",
  DIAGNOSTIC: "Kiểm tra chẩn đoán",
  MOCK: "Thi thử",
  DRILL: "Luyện tập theo giờ",
};
export const repetitionModeLabels: Record<RepetitionMode, string> = {
  UNSEEN_ONLY: "Chỉ câu học sinh chưa gặp",
  PREVIOUSLY_INCORRECT: "Chỉ câu học sinh đã làm sai",
  ALLOW_REPEAT: "Cho phép lặp lại",
  MIXED: "Kết hợp câu chưa gặp và câu đã sai",
};
