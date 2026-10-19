import { useState } from "react";
import type { LoginSession } from "@teachmate/auth";
import { deleteQuestion, type Question } from "./api";

export function QuestionDeleteAction({
  baseUrl,
  session,
  workspaceId,
  question,
  onDeleted,
}: {
  baseUrl: string;
  session: LoginSession;
  workspaceId: string;
  question: Question;
  onDeleted: () => Promise<void>;
}) {
  const [confirming, setConfirming] = useState(false);
  const [pending, setPending] = useState(false);
  const [error, setError] = useState("");
  async function remove() {
    setPending(true);
    setError("");
    try {
      await deleteQuestion(baseUrl, session, workspaceId, question.id, question.version);
      await onDeleted();
    } catch (reason) {
      setError(
        reason instanceof Error ? reason.message : "Không thể xoá câu hỏi. Vui lòng thử lại.",
      );
    } finally {
      setPending(false);
    }
  }
  return (
    <section className="border-line mt-5 border-t pt-4" aria-label="Xoá câu hỏi">
      <p className="text-muted text-sm">
        Chỉ xoá vĩnh viễn câu hỏi chưa từng phát hành. Câu hỏi đã phát hành cần chuyển sang Lưu trữ.
      </p>
      {error && (
        <p role="alert" className="mt-2 text-sm text-red-700">
          {error}
        </p>
      )}
      {confirming ? (
        <div className="mt-3 flex flex-wrap items-center gap-3">
          <p className="text-sm">Xoá vĩnh viễn câu hỏi và toàn bộ phiên bản chưa phát hành?</p>
          <button
            type="button"
            className="rounded-lg border px-3 py-2 text-sm text-red-700"
            disabled={pending}
            onClick={() => void remove()}
          >
            {pending ? "Đang xoá…" : "Xác nhận xoá"}
          </button>
          <button
            type="button"
            className="rounded-lg border px-3 py-2 text-sm"
            disabled={pending}
            onClick={() => setConfirming(false)}
          >
            Huỷ
          </button>
        </div>
      ) : (
        <button
          type="button"
          className="mt-3 rounded-lg border px-3 py-2 text-sm text-red-700"
          onClick={() => setConfirming(true)}
        >
          Xoá câu hỏi
        </button>
      )}
    </section>
  );
}
