export type CurriculumNode = {
  level: "CHAPTER" | "LESSON" | "CONCEPT";
  id: string;
  name: string;
  description?: string | null;
};

export const LEVEL_LABELS: Record<CurriculumNode["level"], string> = {
  CHAPTER: "chương",
  LESSON: "bài học",
  CONCEPT: "concept",
};
