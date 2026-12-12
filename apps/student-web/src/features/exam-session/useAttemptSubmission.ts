import { useRef, useState } from "react";
import { ApiError } from "@teachmate/api-client";
import type { AttemptSubmission, AttemptSubmissionReceipt, examSessionApi } from "./api";

type SubmissionState =
  | { kind: "idle" | "pending" }
  | { kind: "confirmed"; receipt: AttemptSubmissionReceipt }
  | { kind: "error"; message: string; reload: boolean }
  | { kind: "uncertain" };

export function useAttemptSubmission(
  attemptId: string,
  api: Pick<ReturnType<typeof examSessionApi>, "submit">,
  onSuccess: () => void,
) {
  const [state, setState] = useState<SubmissionState>({ kind: "idle" });
  const pending = useRef(false);
  const request = useRef<AttemptSubmission | null>(null);

  async function send(answerVersions?: Record<string, number>) {
    if (pending.current) return;
    if (answerVersions) request.current = { key: crypto.randomUUID(), answerVersions };
    if (!request.current) return;
    pending.current = true;
    setState({ kind: "pending" });
    try {
      const receipt = await api.submit(attemptId, request.current);
      if (
        receipt?.attemptId !== attemptId ||
        receipt.status !== "SUBMITTED" ||
        !Number.isFinite(Date.parse(receipt.submittedAt))
      ) {
        setState({ kind: "uncertain" });
        return;
      }
      onSuccess();
      setState({ kind: "confirmed", receipt });
    } catch (error) {
      if (
        error instanceof ApiError &&
        error.status >= 400 &&
        error.status < 500 &&
        error.status !== 408
      ) {
        request.current = null;
        setState({
          kind: "error",
          message: error.message,
          reload: [403, 404, 409].includes(error.status),
        });
      } else {
        // The server may have committed even when the response could not be read.
        setState({ kind: "uncertain" });
      }
    } finally {
      pending.current = false;
    }
  }

  return { state, send };
}
