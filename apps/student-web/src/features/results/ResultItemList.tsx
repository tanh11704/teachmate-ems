import { QUESTION_LABELS } from "../exam-session/answers";
import { QuestionContent } from "../exam-session/QuestionContent";
import type { ItemOutcome, ResultAnswer, StudentItemResult } from "./api";
import { formatPoints } from "./format";
import { CheckIcon, ClockIcon, XIcon } from "./icons";

const outcomeStyle = {
  CORRECT: { label: "Đúng", tone: "bg-success/15 text-ink", Icon: CheckIcon },
  PARTIALLY_CORRECT: { label: "Đúng một phần", tone: "bg-attention/25 text-ink" },
  INCORRECT: { label: "Sai", tone: "bg-danger-soft text-ink", Icon: XIcon },
  UNANSWERED: { label: "Chưa trả lời", tone: "bg-app text-muted" },
  PENDING_MANUAL_REVIEW: {
    label: "Chờ chấm tay",
    tone: "bg-attention/25 text-ink",
    Icon: ClockIcon,
  },
} satisfies Record<ItemOutcome, { label: string; tone: string; Icon?: typeof ClockIcon }>;

export function ResultItemList({
  items,
  showCorrectAnswer,
}: {
  items: StudentItemResult[];
  showCorrectAnswer: boolean;
}) {
  return (
    <section aria-labelledby="item-results-heading" className="min-w-0 space-y-3">
      <h2 id="item-results-heading" className="text-ink text-xl font-bold">
        Kết quả từng câu
      </h2>
      {items.length === 0 ? (
        <p className="border-line bg-paper text-muted rounded-xl border p-4 text-sm">
          Chưa có kết quả chi tiết.
        </p>
      ) : (
        <ol className="grid min-w-0 gap-3">
          {items.map((item) => (
            <ResultItem key={item.questionId} item={item} showCorrectAnswer={showCorrectAnswer} />
          ))}
        </ol>
      )}
    </section>
  );
}

function ResultItem({
  item,
  showCorrectAnswer,
}: {
  item: StudentItemResult;
  showCorrectAnswer: boolean;
}) {
  const style = outcomeStyle[item.outcome];
  const Icon = "Icon" in style ? style.Icon : null;
  return (
    <li className="border-line bg-paper grid min-w-0 gap-4 rounded-xl border p-4 sm:p-5 lg:grid-cols-[minmax(0,1fr)_auto]">
      <div className="min-w-0 space-y-3">
        <header className="flex min-w-0 flex-wrap items-center gap-2">
          <h3 className="bg-brand-soft text-ink rounded-md px-2.5 py-1 text-sm font-bold">
            Câu {item.position}
          </h3>
          <span className="text-muted text-sm">{QUESTION_LABELS[item.type]}</span>
        </header>
        <QuestionContent content={item.content} />
        {item.options.length > 0 && (
          <ul aria-label="Các phương án" className="grid min-w-0 grid-cols-1 gap-2 sm:grid-cols-2">
            {item.options.map((option) => (
              <li
                key={option.itemKey}
                className="border-line bg-app flex min-w-0 items-start gap-2 rounded-lg border px-3 py-2 text-sm"
              >
                <span className="text-ink shrink-0 font-bold">{option.itemKey}.</span>
                <QuestionContent content={option.content} />
              </li>
            ))}
          </ul>
        )}
        <dl className="border-line grid min-w-0 gap-2 border-t pt-3 text-sm">
          <AnswerRow label="Câu trả lời của bạn" answer={item.studentAnswer} />
          {showCorrectAnswer && item.type !== "ESSAY" && item.correctAnswer && (
            <AnswerRow label="Đáp án đúng" answer={item.correctAnswer} />
          )}
        </dl>
      </div>
      <div className="flex min-w-0 flex-wrap items-center gap-2 lg:flex-col lg:items-end">
        <span
          className={`inline-flex items-center gap-1 rounded-full px-2.5 py-1 text-xs font-semibold ${style.tone}`}
        >
          {Icon && <Icon />} {style.label}
        </span>
        <span className="text-muted text-sm font-semibold tabular-nums">
          {formatPoints(item.score)} / {formatPoints(item.maxScore)} điểm
        </span>
      </div>
    </li>
  );
}

function AnswerRow({ label, answer }: { label: string; answer: ResultAnswer | null }) {
  return (
    <div className="grid min-w-0 gap-x-3 gap-y-0.5 sm:grid-cols-[10rem_minmax(0,1fr)]">
      <dt className="text-muted">{label}</dt>
      <dd className="text-ink wrap-anywhere min-w-0 font-semibold">
        {!answer
          ? "Chưa trả lời"
          : "choiceKey" in answer
            ? answer.choiceKey
            : "text" in answer
              ? answer.text
              : Object.entries(answer.statements)
                  .sort(([left], [right]) => left.localeCompare(right))
                  .map(([key, truth]) => `${key}: ${truth ? "Đúng" : "Sai"}`)
                  .join(" · ")}
      </dd>
    </div>
  );
}
