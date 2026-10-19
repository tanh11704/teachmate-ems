export type CurriculumNode = {
  level: "CHAPTER" | "LESSON" | "CONCEPT";
  id: string;
  name: string;
  description?: string | null;
  parentId?: string;
};

/** A chapter a lesson can move to, or a lesson a concept can move to. */
export type ParentOption = { id: string; label: string };

/** Plain-language wording per level, so every form explains what the teacher is creating. */
export const LEVELS: Record<
  CurriculumNode["level"],
  { label: string; badge: string; example: string; hint: string; deleteRule: string }
> = {
  CHAPTER: {
    label: "chương",
    badge: "Chương",
    example: "Ví dụ: Chương 1. Mệnh đề và tập hợp",
    hint: "Chương là phần lớn của môn học, bên trong chứa các bài học.",
    deleteRule: "Chỉ xóa được khi chương không còn bài học nào.",
  },
  LESSON: {
    label: "bài học",
    badge: "Bài",
    example: "Ví dụ: Bài 1. Mệnh đề",
    hint: "Bài học nằm trong một chương, bên trong chứa các khái niệm cần nắm.",
    deleteRule: "Chỉ xóa được khi bài học không còn khái niệm nào.",
  },
  CONCEPT: {
    label: "khái niệm",
    badge: "Khái niệm",
    example: "Ví dụ: Mệnh đề phủ định",
    hint: "Khái niệm là một ý kiến thức nhỏ mà học sinh cần hiểu, dùng để gắn với câu hỏi.",
    deleteRule: "Không xóa được nếu khái niệm đang được câu hỏi sử dụng.",
  },
};
