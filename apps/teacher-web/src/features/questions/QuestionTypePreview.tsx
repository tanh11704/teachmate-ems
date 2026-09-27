import type { LoginSession } from "@teachmate/auth";
import { useState, type ReactNode } from "react";
import type { AnswerItem, QuestionType } from "./api";
import { QuestionContent } from "./QuestionContent";

export type QuestionPreviewDraft = {
  content: string;
  type: QuestionType;
  answerItems: AnswerItem[];
  shortAnswerMaxLength: number | null;
};

type PreviewProps = {
  draft: QuestionPreviewDraft;
  session: LoginSession;
  workspaceId: string;
};

const previewRenderers: Record<
  Exclude<QuestionType, "ESSAY">,
  (props: PreviewProps) => ReactNode
> = {
  MULTIPLE_CHOICE: (props) => <MultipleChoicePreview {...props} />,
  TRUE_FALSE: (props) => <TrueFalsePreview {...props} />,
  SHORT_ANSWER: (props) => <ShortAnswerPreview {...props} />,
};

export function QuestionTypePreview(props: PreviewProps) {
  const renderer = props.draft.type === "ESSAY" ? null : previewRenderers[props.draft.type];
  return (
    <section className="border-line bg-app mt-5 rounded-2xl border p-4 sm:p-6">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <p className="text-brand text-xs font-bold uppercase tracking-[.14em]">
            Góc nhìn học sinh
          </p>
          <h3 className="mt-1 text-lg font-bold">Xem trước câu hỏi</h3>
        </div>
        <span className="text-muted text-xs">Đáp án đúng được giữ kín trong chế độ này.</span>
      </div>
      <div className="question-content bg-paper border-line mt-5 rounded-xl border p-4 text-base leading-7 sm:p-5">
        {props.draft.content.trim() ? (
          <QuestionContent
            session={props.session}
            value={props.draft.content}
            workspaceId={props.workspaceId}
          />
        ) : (
          <p className="text-muted">Nhập nội dung câu hỏi để xem trước.</p>
        )}
      </div>
      {renderer ? (
        renderer(props)
      ) : (
        <p className="text-muted mt-4 text-sm">Preview tự luận sẽ được bổ sung ở phạm vi sau.</p>
      )}
    </section>
  );
}

function MultipleChoicePreview({ draft, session, workspaceId }: PreviewProps) {
  const [selected, setSelected] = useState<string>();
  return (
    <fieldset className="mt-4 grid gap-3">
      <legend className="sr-only">Chọn một phương án</legend>
      {draft.answerItems.map((item) => (
        <label
          className={`border-line bg-paper flex cursor-pointer items-start gap-3 rounded-xl border p-4 transition ${selected === item.itemKey ? "border-brand ring-brand/20 ring-2" : "hover:border-brand/50"}`}
          key={item.itemKey}
        >
          <input
            checked={selected === item.itemKey}
            className="mt-1"
            name="preview-multiple-choice"
            onChange={() => setSelected(item.itemKey)}
            type="radio"
          />
          <strong>{item.itemKey}.</strong>
          <div className="question-content min-w-0 flex-1">
            {item.content ? (
              <QuestionContent session={session} value={item.content} workspaceId={workspaceId} />
            ) : (
              <span className="text-muted">Chưa nhập phương án</span>
            )}
          </div>
        </label>
      ))}
    </fieldset>
  );
}

function TrueFalsePreview({ draft, session, workspaceId }: PreviewProps) {
  const [answers, setAnswers] = useState<Record<string, boolean | undefined>>({});
  return (
    <div className="mt-4 grid gap-3">
      {draft.answerItems.map((item) => (
        <div
          className="border-line bg-paper grid gap-3 rounded-xl border p-4 sm:grid-cols-[1fr_auto] sm:items-center"
          key={item.itemKey}
        >
          <div className="flex min-w-0 gap-3">
            <strong>{item.itemKey}.</strong>
            <div className="question-content min-w-0">
              {item.content ? (
                <QuestionContent session={session} value={item.content} workspaceId={workspaceId} />
              ) : (
                <span className="text-muted">Chưa nhập nội dung mệnh đề</span>
              )}
            </div>
          </div>
          <div className="grid grid-cols-2 gap-2" role="group" aria-label={`Ý ${item.itemKey}`}>
            {[true, false].map((value) => (
              <button
                aria-pressed={answers[item.itemKey] === value}
                className={`cursor-pointer rounded-lg border px-4 py-2 text-sm font-semibold ${answers[item.itemKey] === value ? "border-brand bg-brand-soft text-brand" : "border-line"}`}
                key={String(value)}
                onClick={() => setAnswers((current) => ({ ...current, [item.itemKey]: value }))}
                type="button"
              >
                {value ? "Đúng" : "Sai"}
              </button>
            ))}
          </div>
        </div>
      ))}
    </div>
  );
}

function ShortAnswerPreview({ draft }: PreviewProps) {
  const maxLength = draft.shortAnswerMaxLength ?? 4;
  const [answer, setAnswer] = useState("");
  return (
    <div className="border-line bg-paper mt-4 rounded-xl border p-4 sm:p-5">
      <label className="text-sm font-semibold" htmlFor="preview-short-answer">
        Câu trả lời
      </label>
      <input
        aria-describedby="preview-short-answer-hint"
        className="sr-only"
        id="preview-short-answer"
        inputMode="decimal"
        maxLength={maxLength}
        onChange={(event) => setAnswer(event.currentTarget.value)}
        value={answer}
      />
      <label className="mt-3 flex cursor-text gap-2" htmlFor="preview-short-answer">
        {Array.from({ length: maxLength }, (_, index) => (
          <span
            className="border-line bg-app grid size-12 place-items-center rounded-lg border text-lg font-bold"
            key={index}
          >
            {answer[index] ?? ""}
          </span>
        ))}
      </label>
      <p className="text-muted mt-3 text-xs" id="preview-short-answer-hint">
        Nhập từ trái sang phải; có thể để trống các ô không dùng bên phải.
      </p>
    </div>
  );
}
