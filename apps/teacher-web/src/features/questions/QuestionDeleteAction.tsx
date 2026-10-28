import { useState } from "react";
import { ApiError } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
import { deleteQuestion, getQuestion, transitionQuestionLifecycle, type Question } from "./api";

export function QuestionDeleteAction({
  baseUrl,
  session,
  workspaceId,
  question,
  onDeleted,
  onArchived,
}: {
  baseUrl: string;
  session: LoginSession;
  workspaceId: string;
  question: Question;
  onDeleted: () => Promise<void>;
  onArchived: (question: Question) => Promise<void>;
}) {
  const [confirming, setConfirming] = useState(false);
  const [pending, setPending] = useState(false);
  const [error, setError] = useState("");
  const [canArchive, setCanArchive] = useState(false);
  async function remove() {
    setPending(true);
    setError("");
    try {
      await deleteQuestion(baseUrl, session, workspaceId, question.id, question.version);
      await onDeleted();
    } catch (reason) {
      setCanArchive(
        reason instanceof ApiError &&
          ["QUESTION_ALREADY_PUBLISHED", "QUESTION_HAS_ATTEMPT_HISTORY"].includes(reason.code),
      );
      setError(
        reason instanceof Error ? reason.message : "Không thể xoá câu hỏi. Vui lòng thử lại.",
      );
    } finally {
      setPending(false);
    }
  }
  async function archive() {
    setPending(true);
    setError("");
    try {
      const latest = await getQuestion(baseUrl, session, workspaceId, question.id);
      const archived =
        latest.lifecycle === "ARCHIVED"
          ? latest
          : await transitionQuestionLifecycle(baseUrl, session, workspaceId, question.id, {
              expectedVersion: latest.version,
              targetLifecycle: "ARCHIVED",
            });
      await onArchived(archived);
      setConfirming(false);
      setCanArchive(false);
    } catch (reason) {
      setError(
        reason instanceof Error ? reason.message : "Không thể lưu trữ câu hỏi. Vui lòng thử lại.",
      );
    } finally {
      setPending(false);
    }
  }
  return (
    <section className="border-line mt-5 border-t pt-4" aria-label="Xoá câu hỏi">
      <h3 className="font-bold">Vùng nguy hiểm</h3>
      <p className="text-muted mt-2 text-sm">
        Chỉ xoá vĩnh viễn câu hỏi chưa từng phát hành. Câu hỏi đã phát hành cần chuyển sang Lưu trữ.
      </p>
      {error && (
        <p role="alert" className="mt-2 text-sm text-red-700">
          {error}
        </p>
      )}
      {canArchive && question.visibility === "PRIVATE" && question.lifecycle === "READY" && (
        <button
          type="button"
          className="mt-3 rounded-lg border px-3 py-2 text-sm"
          disabled={pending}
          onClick={() => void archive()}
        >
          {pending ? "Đang xử lý…" : "Lưu trữ câu hỏi"}
        </button>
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
