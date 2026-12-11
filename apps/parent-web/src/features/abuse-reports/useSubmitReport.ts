import { useRef, useState } from "react";
import { ApiError } from "@teachmate/api-client";
import {
  moderationProblem,
  personalModerationApi,
  type ReportCategory,
} from "@teachmate/api-client/moderation";

const base = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";

export function useSubmitReport(token: string) {
  const pending = useRef(false);
  const [busy, setBusy] = useState(false);
  const [received, setReceived] = useState(false);
  const [error, setError] = useState("");

  async function submit(targetId: string, category: ReportCategory, description: string) {
    if (pending.current) return;
    pending.current = true;
    setBusy(true);
    setError("");
    try {
      await personalModerationApi(base, token).report(targetId, category, description.trim());
      setReceived(true);
    } catch (cause) {
      setError(
        cause instanceof ApiError && cause.status === 429
          ? "Bạn đã gửi quá nhiều báo cáo. Vui lòng thử lại sau."
          : moderationProblem(cause, "Không thể gửi báo cáo. Vui lòng thử lại."),
      );
    } finally {
      pending.current = false;
      setBusy(false);
    }
  }

  return { busy, received, error, submit, clearError: () => setError("") };
}
