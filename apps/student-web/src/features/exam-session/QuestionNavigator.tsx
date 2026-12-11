import { Button } from "@teachmate/ui";
import { ClipboardIcon } from "../assigned-assessments/icons";
import type { StudentAttemptItem } from "./api";
import { isAnswered } from "./answers";
import type { AnswerWorkspace, DraftState } from "./useAnswerDrafts";

function questionStatus(item: StudentAttemptItem, state: DraftState) {
  if (state.status === "error" || state.status === "dirty") return "chưa lưu";
  if (isAnswered(state.draft, item)) return "đã trả lời";
  if (state.draft) return "đang làm";
  return "chưa trả lời";
}

export function QuestionNavigator({
  items,
  workspace,
}: {
  items: StudentAttemptItem[];
  workspace: AnswerWorkspace;
}) {
  return (
    <nav
      className="border-line bg-paper min-w-0 space-y-4 rounded-xl border p-4 lg:sticky lg:top-6"
      aria-label="Điều hướng câu hỏi"
    >
      <div className="space-y-1">
        <h3 className="text-ink flex items-center gap-2 text-base font-bold">
          <ClipboardIcon /> Danh sách câu hỏi
        </h3>
        <p className="text-muted text-sm tabular-nums">
          Đã trả lời {workspace.answered}/{workspace.total}
        </p>
      </div>
      <ol className="grid min-w-0 grid-cols-5 gap-1.5 sm:gap-2">
        {items.map((item, index) => {
          const state = workspace.drafts[item.questionId];
          const status = questionStatus(item, state);
          const current = workspace.index === index;
          const appearance = {
            "chưa lưu": "border-danger bg-danger-soft",
            "đã trả lời": "border-brand bg-brand-soft",
            "đang làm": "border-attention bg-app",
            "chưa trả lời": "border-line bg-app",
          }[status];
          return (
            <li className="min-w-0" key={item.questionId}>
              <Button
                type="button"
                className={`text-ink focus-visible:outline-ink hover:border-ink relative flex min-h-11 w-full items-center justify-center rounded-lg border px-1 text-sm font-bold tabular-nums ${current ? "border-brand bg-brand" : appearance}`}
                aria-current={current ? "step" : undefined}
                aria-label={`Câu ${item.position}, ${status}`}
                onClick={() => workspace.goTo(index)}
              >
                {item.position}
                {status === "chưa lưu" && (
                  <span
                    aria-hidden="true"
                    className="bg-danger absolute right-1 top-1 size-1.5 rounded-full"
                  />
                )}
                {status === "đang làm" && (
                  <span
                    aria-hidden="true"
                    className="bg-attention absolute right-1 top-1 size-1.5 rounded-full"
                  />
                )}
              </Button>
            </li>
          );
        })}
      </ol>
      <div className="border-line text-muted flex flex-wrap items-center gap-x-3 gap-y-2 border-t pt-3 text-xs">
        <span className="flex items-center gap-1.5">
          <span className="border-brand bg-brand-soft size-2.5 rounded-sm border" /> Đã trả lời
        </span>
        <span className="flex items-center gap-1.5">
          <span className="bg-attention size-2.5 rounded-full" /> Đang làm
        </span>
        <span className="flex items-center gap-1.5">
          <span className="bg-danger size-2.5 rounded-full" /> Chưa lưu
        </span>
      </div>
    </nav>
  );
}
