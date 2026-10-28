import type { AssessmentPolicy, AssessmentType } from "./api";

// Product-approved TM-54 presets. Keep v1 unchanged when adding a future version.
// Empty availability values deliberately require the teacher to enter an actual schedule.
export const assessmentPresetsV1 = {
  version: 1,
  policies: {
    QUIZ: {
      durationSeconds: 900,
      maxAttempts: 1,
      feedbackReleaseMode: "AFTER_FINAL_SUBMISSION",
      feedbackDetailLevel: "SCORE_AND_CORRECTNESS",
      shuffleQuestions: true,
      shuffleAnswers: true,
      reconnectGraceSeconds: 120,
      opensAt: "",
      closesAt: "",
    },
    HOMEWORK: {
      durationSeconds: 0,
      maxAttempts: 3,
      feedbackReleaseMode: "AFTER_FINAL_SUBMISSION",
      feedbackDetailLevel: "FULL_EXPLANATION",
      shuffleQuestions: false,
      shuffleAnswers: false,
      reconnectGraceSeconds: 300,
      opensAt: "",
      closesAt: "",
    },
    DIAGNOSTIC: {
      durationSeconds: 1800,
      maxAttempts: 1,
      feedbackReleaseMode: "AFTER_FINAL_SUBMISSION",
      feedbackDetailLevel: "SCORE_ONLY",
      shuffleQuestions: true,
      shuffleAnswers: true,
      reconnectGraceSeconds: 120,
      opensAt: "",
      closesAt: "",
    },
    MOCK: {
      durationSeconds: 3600,
      maxAttempts: 1,
      feedbackReleaseMode: "AFTER_WINDOW_CLOSE",
      feedbackDetailLevel: "SCORE_AND_CORRECTNESS",
      shuffleQuestions: true,
      shuffleAnswers: true,
      reconnectGraceSeconds: 120,
      opensAt: "",
      closesAt: "",
    },
    DRILL: {
      durationSeconds: 600,
      maxAttempts: 3,
      feedbackReleaseMode: "AFTER_FINAL_SUBMISSION",
      feedbackDetailLevel: "FULL_EXPLANATION",
      shuffleQuestions: true,
      shuffleAnswers: true,
      reconnectGraceSeconds: 120,
      opensAt: "",
      closesAt: "",
    },
  },
} as const satisfies { version: number; policies: Record<AssessmentType, AssessmentPolicy> };

export const typeDefaults = assessmentPresetsV1.policies;
