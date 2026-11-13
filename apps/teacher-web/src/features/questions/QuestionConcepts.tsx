import type { Question } from "./api";

export function QuestionConcepts({
  question,
  compact = false,
}: {
  question: Question;
  compact?: boolean;
}) {
  const mappings = [...(question.conceptMappings ?? [])].sort(
    (left, right) => Number(right.primary) - Number(left.primary),
  );
  const missing = "Khái niệm không còn hiển thị";
  if (!mappings.length && !question.concepts.length) return <>Chưa gắn khái niệm</>;
  return (
    <>
      {mappings.map((item, index) => (
        <span className={compact ? undefined : "mb-2 block"} key={item.conceptId}>
          {compact && index > 0 && " · "}
          {item.name ?? missing}
          {item.primary && " (chính)"}
          {!item.selectable && " — Đã ẩn"}
          {!compact && (
            <span className="text-muted block text-sm">
              {[item.subjectName, item.chapterName, item.lessonName]
                .map((label) => label ?? missing)
                .join(" › ")}
            </span>
          )}
        </span>
      ))}
      {question.concepts.length > 0 && (
        <span className={compact ? undefined : "block"}>
          {compact && mappings.length > 0 && " · "}Tag cũ: {question.concepts.join(" · ")}
        </span>
      )}
    </>
  );
}
