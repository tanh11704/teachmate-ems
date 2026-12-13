import { useId } from "react";
import { Button } from "@teachmate/ui";
import type { StudentAttemptItem } from "./api";
import { sanitizeShortAnswer } from "./answers";
import { AlertIcon, EraserIcon } from "./icons";
import { QuestionContent } from "./QuestionContent";
import type { CbtTelemetryRecorder } from "./telemetry/recorder";
import type { AnswerWorkspace } from "./useAnswerDrafts";

const optionKeyClass =
  "bg-brand-soft text-ink inline-flex size-8 shrink-0 items-center justify-center rounded-full text-sm font-bold";

export function AnswerInput({
  item,
  workspace,
  recordAnswer,
}: {
  item: StudentAttemptItem;
  workspace: AnswerWorkspace;
  recordAnswer: CbtTelemetryRecorder["answer"];
}) {
  const id = useId();
  const { questionId, type, options } = item;
  const { draft, saved, status } = workspace.drafts[questionId];
  const { locked } = workspace;
  const max = item.shortAnswerMaxLength ?? 4;
  const text = draft?.kind === "text" ? draft.text : "";
  const statements = draft?.kind === "trueFalse" ? draft.statements : {};
  const chosenStatements = Object.keys(statements).length;

  function changeText(raw: string) {
    if (locked) return;
    const value = sanitizeShortAnswer(raw, max);
    if (workspace.changeText(questionId, value)) recordAnswer(questionId, value);
  }

  if (type === "ESSAY") {
    return (
      <p className="bg-app text-muted flex items-start gap-2 rounded-lg px-4 py-3 text-sm">
        <AlertIcon /> Câu tự luận chưa hỗ trợ trả lời trực tuyến.
      </p>
    );
  }

  return (
    <div className="min-w-0 space-y-4">
      {type === "MULTIPLE_CHOICE" && (
        <fieldset className="min-w-0 space-y-2" disabled={locked}>
          <legend className="text-ink mb-2 text-sm font-semibold">Chọn một phương án</legend>
          {options.map(({ itemKey, content }) => (
            <label
              className="border-line bg-paper focus-within:outline-ink has-[:checked]:border-brand has-[:checked]:bg-brand-soft has-[:enabled]:hover:border-brand grid min-h-11 min-w-0 grid-cols-[auto_auto_minmax(0,1fr)] items-start gap-2 rounded-lg border px-3 py-2.5 focus-within:outline-2 focus-within:outline-offset-1 has-[:enabled]:cursor-pointer has-[:enabled]:active:brightness-95 sm:gap-3"
              key={itemKey}
            >
              <input
                className="accent-brand mt-2 size-4 cursor-pointer disabled:cursor-default"
                type="radio"
                name={id}
                checked={draft?.kind === "choice" && draft.selectedKey === itemKey}
                onChange={() => {
                  if (workspace.select(questionId, { kind: "choice", selectedKey: itemKey })) {
                    recordAnswer(questionId, itemKey);
                  }
                }}
              />
              <span className={optionKeyClass}>{itemKey}</span>
              <div className="min-w-0 self-center leading-relaxed">
                <QuestionContent content={content} />
              </div>
            </label>
          ))}
        </fieldset>
      )}
      {type === "TRUE_FALSE" && (
        <fieldset className="min-w-0 space-y-2" disabled={locked}>
          <legend className="text-ink mb-2 text-sm font-semibold">
            Chọn đúng hoặc sai cho từng ý
          </legend>
          {options.map(({ itemKey, content }) => (
            <fieldset
              className="border-line bg-paper grid min-w-0 items-center gap-3 rounded-lg border px-3 py-2.5 sm:grid-cols-[minmax(0,1fr)_10.5rem]"
              key={itemKey}
            >
              <legend className="sr-only">Ý {itemKey}</legend>
              <div className="grid min-w-0 grid-cols-[auto_minmax(0,1fr)] items-start gap-3">
                <span className={optionKeyClass} aria-hidden="true">
                  {itemKey}
                </span>
                <div
                  className="min-w-0 self-center leading-relaxed"
                  id={`${id}-statement-${itemKey}`}
                >
                  <QuestionContent content={content} />
                </div>
              </div>
              <div className="bg-app grid min-w-0 grid-cols-2 gap-1 rounded-lg p-1">
                {([true, false] as const).map((value) => (
                  <label
                    className="bg-paper border-line focus-within:outline-ink has-[:checked]:border-brand has-[:checked]:bg-brand-soft has-[:enabled]:hover:border-brand flex min-h-11 min-w-0 items-center justify-center rounded-md border px-2 text-sm font-semibold focus-within:outline-2 focus-within:outline-offset-1 has-[:enabled]:cursor-pointer has-[:enabled]:active:brightness-95"
                    key={String(value)}
                  >
                    <input
                      className="sr-only"
                      type="radio"
                      name={`${id}-${itemKey}`}
                      aria-describedby={`${id}-statement-${itemKey}`}
                      checked={statements[itemKey] === value}
                      onChange={() => {
                        const next = workspace.chooseStatement(questionId, itemKey, value);
                        if (next) recordAnswer(questionId, Object.keys(next), next);
                      }}
                    />
                    {value ? "Đúng" : "Sai"}
                  </label>
                ))}
              </div>
            </fieldset>
          ))}
          <p className="text-muted text-sm">
            {chosenStatements}/{options.length} ý đã chọn
          </p>
        </fieldset>
      )}
      {type === "SHORT_ANSWER" && (
        <div className="min-w-0 space-y-2">
          <label className="block text-sm font-semibold" htmlFor={id}>
            Câu trả lời của bạn
          </label>
          <input
            className="border-line bg-paper text-ink focus-visible:outline-ink read-only:bg-app min-h-12 w-full rounded-lg border px-4 py-2 text-2xl tabular-nums tracking-[.2em] focus-visible:outline-2 focus-visible:outline-offset-1 sm:max-w-60"
            id={id}
            value={text}
            inputMode="decimal"
            autoComplete="off"
            maxLength={max}
            readOnly={locked}
            aria-describedby={`${id}-hint ${id}-count`}
            onChange={(event) => changeText(event.target.value)}
            onPaste={(event) => {
              if (locked) return;
              const pasted = event.clipboardData.getData("text/plain");
              if (!pasted) return;
              event.preventDefault();
              const input = event.currentTarget;
              const start = input.selectionStart ?? input.value.length;
              const end = input.selectionEnd ?? start;
              const raw = input.value.slice(0, start) + pasted + input.value.slice(end);
              changeText(raw);
            }}
            onBlur={() => workspace.saveDirty(questionId)}
            onKeyDown={(event) => {
              if (event.key === "Enter" && !event.nativeEvent.isComposing) {
                event.preventDefault();
                workspace.saveDirty(questionId);
              }
            }}
          />
          <div className="text-muted flex flex-wrap items-baseline gap-x-3 gap-y-1 text-sm">
            <p id={`${id}-hint`}>Tối đa {max} ký tự: chữ số, dấu phẩy, dấu trừ ở đầu.</p>
            <span id={`${id}-count`} className="font-medium tabular-nums">
              {text.length}/{max}
            </span>
          </div>
        </div>
      )}
      <Button
        type="button"
        className="border-line text-ink hover:bg-app hover:border-brand inline-flex min-h-11 w-full items-center justify-center gap-2 rounded-lg border px-3 py-2 text-sm font-semibold disabled:opacity-45 sm:w-auto"
        disabled={
          locked ||
          (status === "saving" && draft?.kind !== "text") ||
          (!draft && !(status === "dirty" && saved))
        }
        onClick={() => {
          if (workspace.clear(questionId)) recordAnswer(questionId, null);
        }}
      >
        <EraserIcon /> Xóa câu trả lời
      </Button>
    </div>
  );
}
