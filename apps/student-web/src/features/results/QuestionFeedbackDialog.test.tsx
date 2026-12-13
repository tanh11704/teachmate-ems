// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import type { StudentItemResult } from "./api";
import { QuestionFeedbackDialog } from "./QuestionFeedbackDialog";
import type { SubmitFeedbackState } from "./useQuestionFeedback";
import { useState } from "react";

const item: StudentItemResult = {
  position: 2,
  questionId: "q2",
  type: "MULTIPLE_CHOICE",
  content: "Chọn đáp án đúng.",
  options: [
    { itemKey: "A", content: "1" },
    { itemKey: "B", content: "2" },
  ],
  studentAnswer: { choiceKey: "A" },
  outcome: "INCORRECT",
  score: 0,
  maxScore: 1,
  correctAnswer: { choiceKey: "B" },
};

beforeEach(() => {
  HTMLDialogElement.prototype.showModal = function () {
    this.open = true;
  };
  HTMLDialogElement.prototype.close = function () {
    this.open = false;
  };
});

afterEach(() => {
  cleanup();
});

it("requires category and comment and counts characters up to 1000", () => {
  const onSubmit = vi.fn().mockResolvedValue(false);
  function Harness() {
    const [state, setState] = useState<SubmitFeedbackState>({ kind: "idle" });
    return (
      <QuestionFeedbackDialog
        item={item}
        submitState={state}
        onSubmit={async (qid, category, comment) => {
          if (!category) {
            setState({
              kind: "error",
              message: "Vui lòng kiểm tra thông tin phản hồi.",
              fieldErrors: { category: "Vui lòng chọn loại phản hồi." },
            });
            return false;
          }
          return onSubmit(qid, category, comment);
        }}
        onClose={vi.fn()}
      />
    );
  }

  render(<Harness />);
  const dialog = screen.getByRole("dialog", { name: "Báo lỗi Câu 2" });
  expect(within(dialog).getByText("0/1000 ký tự")).toBeTruthy();

  const textarea = within(dialog).getByLabelText<HTMLTextAreaElement>("Mô tả chi tiết");
  expect(textarea.maxLength).toBe(1000);
  fireEvent.change(textarea, { target: { value: "Đáp án đúng phải là C" } });
  expect(within(dialog).getByText("21/1000 ký tự")).toBeTruthy();

  fireEvent.click(within(dialog).getByRole("button", { name: "Gửi phản hồi" }));
  expect(onSubmit).not.toHaveBeenCalled();
  expect(within(dialog).getByText("Vui lòng chọn loại phản hồi.")).toBeTruthy();
});

it("shows pending state while submitting and renders server errors in Vietnamese", async () => {
  let resolveSubmit!: (ok: boolean) => void;
  const onClose = vi.fn();

  function Harness({ initialState }: { initialState: SubmitFeedbackState }) {
    const [state, setState] = useState<SubmitFeedbackState>(initialState);
    return (
      <QuestionFeedbackDialog
        item={item}
        submitState={state}
        onSubmit={() => {
          setState({ kind: "pending" });
          return new Promise<boolean>((resolve) => {
            resolveSubmit = resolve;
          });
        }}
        onClose={onClose}
      />
    );
  }

  const view = render(<Harness initialState={{ kind: "idle" }} />);
  const dialog = screen.getByRole("dialog", { name: "Báo lỗi Câu 2" });
  fireEvent.click(within(dialog).getByLabelText("Đáp án có thể sai"));
  fireEvent.change(within(dialog).getByLabelText("Mô tả chi tiết"), {
    target: { value: "Em thấy đáp án chưa chính xác." },
  });
  fireEvent.click(within(dialog).getByRole("button", { name: "Gửi phản hồi" }));

  expect(
    within(dialog).getByRole<HTMLButtonElement>("button", { name: "Đang gửi…" }).disabled,
  ).toBe(true);
  await act(async () => resolveSubmit(true));
  expect(onClose).toHaveBeenCalledOnce();

  view.unmount();
  render(
    <QuestionFeedbackDialog
      item={item}
      submitState={{
        kind: "error",
        message: "Em đã gửi phản hồi cho câu này.",
        fieldErrors: { comment: "Vui lòng nhập nội dung phản hồi từ 1 đến 1000 ký tự." },
      }}
      onSubmit={vi.fn().mockResolvedValue(false)}
      onClose={vi.fn()}
    />,
  );
  const alerts = screen.getAllByRole("alert");
  expect(alerts.some((el) => el.textContent?.includes("Em đã gửi phản hồi cho câu này."))).toBe(
    true,
  );
  expect(
    alerts.some((el) =>
      el.textContent?.includes("Vui lòng nhập nội dung phản hồi từ 1 đến 1000 ký tự."),
    ),
  ).toBe(true);
});
