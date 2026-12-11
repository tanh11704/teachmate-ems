import { useState } from "react";
import { ApiError } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
import {
  getQuestion,
  listQuestionHandoverTargets,
  saveQuestionHandover,
  type Question,
  type QuestionHandoverTarget,
} from "./api";

export type HandoverAction = "transfer" | "archive";

function errorMessage(error: unknown) {
  if (error instanceof ApiError) {
    if (error.status === 403) return "Bạn không còn quyền xử lý câu hỏi này.";
    if (error.status === 404) return "Câu hỏi không còn khả dụng để bàn giao.";
    return error.fieldErrors[0]?.message || error.message;
  }
  return "Không thể kết nối. Vui lòng thử lại.";
}

export function useQuestionHandover({
  baseUrl,
  session,
  workspaceId,
  question,
  onPendingChange,
  onChanged,
}: {
  baseUrl: string;
  session: LoginSession;
  workspaceId: string;
  question: Question;
  onPendingChange: (pending: boolean) => void;
  onChanged: (question: Question, action?: HandoverAction) => void;
}) {
  const [action, setAction] = useState<HandoverAction | null>(null);
  const [recipients, setRecipients] = useState<QuestionHandoverTarget[] | null>(null);
  const [loading, setLoading] = useState(false);
  const [pending, setPending] = useState(false);
  const [error, setError] = useState("");
  const [needsRefresh, setNeedsRefresh] = useState(false);

  function report(error: unknown) {
    setError(errorMessage(error));
    setNeedsRefresh(error instanceof ApiError && [403, 404, 409].includes(error.status));
  }

  async function open(next: HandoverAction) {
    setAction(next);
    setError("");
    setNeedsRefresh(false);
    if (next !== "transfer") return;
    setLoading(true);
    setRecipients(null);
    try {
      setRecipients(await listQuestionHandoverTargets(baseUrl, session, workspaceId, question.id));
    } catch (error) {
      report(error);
    } finally {
      setLoading(false);
    }
  }

  async function submit(reason: string, newAuthorAccountId: string) {
    if (!action || pending || needsRefresh) return;
    const input = { reason: reason.trim(), expectedVersion: question.version };
    setPending(true);
    onPendingChange(true);
    setError("");
    try {
      const saved = await saveQuestionHandover(
        baseUrl,
        session,
        workspaceId,
        question.id,
        action === "transfer" ? { ...input, action, newAuthorAccountId } : { ...input, action },
      );
      setAction(null);
      onChanged(saved, action);
    } catch (error) {
      report(error);
    } finally {
      setPending(false);
      onPendingChange(false);
    }
  }

  async function refresh() {
    setPending(true);
    onPendingChange(true);
    try {
      const latest = await getQuestion(baseUrl, session, workspaceId, question.id);
      setAction(null);
      onChanged(latest);
    } catch (error) {
      report(error);
    } finally {
      setPending(false);
      onPendingChange(false);
    }
  }

  return {
    action,
    recipients,
    loading,
    pending,
    error,
    needsRefresh,
    open,
    submit,
    refresh,
    close: () => setAction(null),
  };
}
