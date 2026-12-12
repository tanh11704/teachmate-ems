import { ApiError } from "@teachmate/api-client";
import { useMemo, useRef, useState } from "react";
import { draftApi, type DraftApi } from "./api";
import { messageOf, useLatest } from "./useDraftCurriculum";

export const HISTORY_SIZE = 20;
const readChanges = (api: DraftApi, _id: string, signal: AbortSignal) => api.getChanges(signal);
const readHistory = (api: DraftApi, _id: string, signal: AbortSignal) =>
  api.listReleases(HISTORY_SIZE, signal);

export type PublishOutcome =
  | { kind: "published"; version: number }
  | { kind: "stale" }
  | { kind: "noChanges" }
  | { kind: "invalid"; message: string }
  | { kind: "failed"; message: string };

/** Changes are read only while reviewing, so each visit compares against the latest draft. */
export function usePublishing(
  token: string,
  tenantId: string,
  accountId: string,
  reviewing: boolean,
) {
  const api = useMemo(() => draftApi(token, tenantId), [token, tenantId]);
  const [revision, setRevision] = useState(0);
  const [sending, setSending] = useState(false);
  const pending = useRef(false);
  const changes = useLatest(api, reviewing ? "" : undefined, revision, readChanges);
  const history = useLatest(api, "", revision, readHistory);
  const changesStatus = changes.error instanceof ApiError ? changes.error.status : undefined;

  async function publish(note: string, expectedVersion: number): Promise<PublishOutcome | null> {
    if (pending.current) return null;
    pending.current = true;
    setSending(true);
    try {
      const release = await api.publish(note, expectedVersion);
      return { kind: "published", version: release.version };
    } catch (reason) {
      if (!(reason instanceof ApiError))
        return { kind: "failed", message: messageOf(reason, failedMessage) };
      if (reason.code === "CURRICULUM_TAXONOMY_RELEASE_STALE") {
        // A retry after a lost response is also stale; the newest release shows if it was ours.
        const latest = (await api.listReleases(1).catch(() => null))?.items[0];
        return latest && latest.publishedBy === accountId && latest.note === note.trim()
          ? { kind: "published", version: latest.version }
          : { kind: "stale" };
      }
      if (reason.code === "CURRICULUM_TAXONOMY_NO_CHANGES") return { kind: "noChanges" };
      if (reason.status === 422) return { kind: "invalid", message: messageOf(reason, "") };
      return { kind: "failed", message: messageOf(reason, failedMessage) };
    } finally {
      pending.current = false;
      setSending(false);
      setRevision((value) => value + 1);
    }
  }

  return {
    changes: changes.data,
    loadingChanges: changes.loading,
    changesError:
      changes.error === undefined ? "" : messageOf(changes.error, "Không tải được các thay đổi."),
    canRetryChanges: changesStatus !== 401 && changesStatus !== 403,
    history: history.data,
    loadingHistory: history.loading && !history.data,
    historyError:
      history.error === undefined
        ? ""
        : messageOf(history.error, "Không tải được lịch sử phát hành."),
    reload: () => setRevision((value) => value + 1),
    sending,
    publish,
  };
}

export type Publishing = ReturnType<typeof usePublishing>;

const failedMessage = "Chưa phát hành được. Hãy kiểm tra kết nối mạng rồi thử lại.";
