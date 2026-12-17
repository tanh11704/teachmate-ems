import { Button, CountedTextarea, Dialog } from "@teachmate/ui";
import { useState, type FormEvent } from "react";
import type { QuestionFeedbackCategory, StudentItemResult } from "./api";
import { AlertIcon } from "./icons";
import type { SubmitFeedbackState } from "./useQuestionFeedback";

const FEEDBACK_CATEGORIES: { value: QuestionFeedbackCategory; label: string }[] = [
  { value: "WRONG_ANSWER_KEY", label: "Đáp án có thể sai" },
  { value: "UNCLEAR_CONTENT", label: "Đề không rõ ràng" },
  { value: "CONTENT_ERROR", label: "Lỗi nội dung/chính tả" },
  { value: "OTHER", label: "Khác" },
];

export function QuestionFeedbackDialog({
  item,
  submitState,
  onSubmit,
  onClose,
}: {
  item: StudentItemResult;
  submitState: SubmitFeedbackState;
  onSubmit: (
    questionId: string,
    category: QuestionFeedbackCategory | "",
    comment: string,
  ) => Promise<boolean>;
  onClose: () => void;
}) {
  const [category, setCategory] = useState<QuestionFeedbackCategory | "">("");
  const [comment, setComment] = useState("");

  const busy = submitState.kind === "pending";
  const fieldErrors = submitState.kind === "error" ? submitState.fieldErrors : {};

  function handleSubmit(event: FormEvent) {
    event.preventDefault();
    void onSubmit(item.questionId, category, comment).then((ok) => {
      if (ok) onClose();
    });
  }

  return (
    <Dialog
      title={`Báo lỗi Câu ${item.position}`}
      description="Phản hồi của bạn sẽ được gửi tới giáo viên để kiểm tra lại câu hỏi và đáp án."
      busy={busy}
      onClose={onClose}
    >
      <form noValidate onSubmit={handleSubmit} className="mt-4 min-w-0 space-y-4">
        <fieldset className="min-w-0 space-y-2" disabled={busy}>
          <legend className="text-ink text-sm font-semibold">Loại phản hồi</legend>
          <div className="grid min-w-0 gap-2">
            {FEEDBACK_CATEGORIES.map((option) => (
              <label
                key={option.value}
                className="border-line bg-app hover:border-brand flex min-h-11 min-w-0 cursor-pointer items-center gap-3 rounded-xl border px-3 py-2 text-sm"
              >
                <input
                  type="radio"
                  name="feedbackCategory"
                  value={option.value}
                  checked={category === option.value}
                  onChange={() => setCategory(option.value)}
                  className="accent-brand size-4 shrink-0"
                />
                <span className="text-ink wrap-anywhere font-medium">{option.label}</span>
              </label>
            ))}
          </div>
          {fieldErrors.category && (
            <p role="alert" className="text-danger text-sm">
              {fieldErrors.category}
            </p>
          )}
        </fieldset>

        <CountedTextarea
          label="Mô tả chi tiết"
          value={comment}
          limit={1000}
          required
          disabled={busy}
          error={fieldErrors.comment}
          onChange={setComment}
        />

        {submitState.kind === "error" && (
          <div
            role="alert"
            className="border-danger bg-danger-soft text-ink flex min-w-0 items-start gap-2 rounded-xl border p-3 text-sm"
          >
            <AlertIcon />
            <span className="wrap-anywhere min-w-0 flex-1">{submitState.message}</span>
          </div>
        )}

        <div className="flex flex-wrap justify-end gap-2 pt-2">
          <Button
            type="button"
            disabled={busy}
            onClick={onClose}
            className="border-line bg-paper text-ink hover:border-brand hover:bg-brand-soft min-h-11 rounded-lg border px-4 py-2 text-sm font-semibold disabled:opacity-50"
          >
            Hủy
          </Button>
          <Button
            type="submit"
            disabled={busy}
            className="bg-brand min-h-11 rounded-lg px-4 py-2 text-sm font-semibold text-white enabled:hover:brightness-95 disabled:opacity-50"
          >
            {busy ? "Đang gửi…" : "Gửi phản hồi"}
          </Button>
        </div>
      </form>
    </Dialog>
  );
}
