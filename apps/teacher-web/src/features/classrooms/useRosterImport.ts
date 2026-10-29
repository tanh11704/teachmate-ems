import { useEffect, useRef, useState } from "react";
import type { LoginSession } from "@teachmate/auth";
import {
  previewRosterImport,
  importRoster,
  type RosterImportPreview,
  type RosterImportReport,
  type RosterImportReportRow,
} from "./api";
const baseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
export function useRosterImport(
  session: LoginSession,
  tenantId: string,
  classroomId: string,
  onChanged: () => void,
) {
  const [file, setFile] = useState<File | null>(null);
  const [preview, setPreview] = useState<RosterImportPreview | null>(null);
  const [report, setReport] = useState<RosterImportReport | null>(null);
  const [phase, setPhase] = useState<"idle" | "previewing" | "ready" | "importing" | "report">(
    "idle",
  );
  const [error, setError] = useState("");
  const guard = useRef(false);
  const request = useRef<AbortController | null>(null);
  useEffect(
    () => () => {
      request.current?.abort();
    },
    [session.user.id, tenantId, classroomId],
  );
  function choose(value: File | null) {
    if (guard.current) return;
    setFile(value);
    setPreview(null);
    setReport(null);
    setError("");
    setPhase("idle");
  }
  async function read(emailColumn?: string) {
    if (!file || guard.current) return;
    if (!file.name.toLowerCase().endsWith(".csv") || file.size > 1048576) {
      setError("Vui lòng chọn tệp CSV UTF-8 không quá 1 MiB.");
      return;
    }
    guard.current = true;
    const controller = new AbortController();
    request.current = controller;
    setPhase("previewing");
    setError("");
    setPreview(null);
    setReport(null);
    try {
      const result = await previewRosterImport(
        baseUrl,
        session,
        tenantId,
        classroomId,
        file,
        emailColumn,
        controller.signal,
      );
      if (!controller.signal.aborted) {
        setPreview(result);
        setPhase("ready");
      }
    } catch (reason) {
      if (!controller.signal.aborted) {
        setError(message(reason));
        setPhase("idle");
      }
    } finally {
      guard.current = false;
    }
  }
  async function commit() {
    if (!preview || guard.current) return false;
    guard.current = true;
    const controller = new AbortController();
    request.current = controller;
    setPhase("importing");
    setError("");
    try {
      const accepted = preview.rows
        .filter((row) => row.outcome !== "FAIL" && row.email !== null)
        .map((row) => ({ rowNumber: row.rowNumber, email: row.email! }));
      const result = await importRoster(
        baseUrl,
        session,
        tenantId,
        classroomId,
        accepted,
        controller.signal,
      );
      if (controller.signal.aborted) return false;
      const rejected: RosterImportReportRow[] = preview.rows
        .filter((row) => row.outcome === "FAIL")
        .map((row) => ({
          rowNumber: row.rowNumber,
          maskedEmail: row.maskedEmail,
          outcome: "FAILED",
          reasonCode: row.reasonCode,
          reason: row.reason,
        }));
      setReport({
        ...result,
        failed: result.failed + rejected.length,
        rows: [...result.rows, ...rejected].sort((a, b) => a.rowNumber - b.rowNumber),
      });
      setPhase("report");
      onChanged();
      return true;
    } catch (reason) {
      if (!controller.signal.aborted) {
        setError(message(reason));
        setPhase("ready");
      }
      return false;
    } finally {
      guard.current = false;
    }
  }
  return {
    file,
    choose,
    read,
    commit,
    preview,
    report,
    error,
    phase,
    busy: phase === "previewing" || phase === "importing",
  };
}
function message(reason: unknown) {
  return reason instanceof Error ? reason.message : "Không thể nhập danh sách. Vui lòng thử lại.";
}
