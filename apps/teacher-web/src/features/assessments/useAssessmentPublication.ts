import { useEffect, useMemo, useRef, useState } from "react";
import { ApiError } from "@teachmate/api-client";
import { hasPermission } from "@teachmate/auth";
import { useActiveWorkspace, useAuthSession } from "@teachmate/auth/react";
import { createRequestId } from "../../shared/createRequestId";
import { assessmentAccess } from "./access";
import {
  assessmentApi,
  type Assessment,
  type AssessmentPublication,
  type PublicationReadiness,
  type PublicationBlockerCode,
} from "./api";
const baseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
export type AssessmentPublicationState = ReturnType<typeof useAssessmentPublication>;

/** `assessment` is null while no saved assessment is selected; nothing is fetched then. */
export function useAssessmentPublication(
  assessment: Assessment | null,
  itemsRevision: number,
  onPublished: () => void | Promise<void>,
) {
  const session = useAuthSession()?.session;
  const workspaceId = useActiveWorkspace()?.activeWorkspace?.workspaceId;
  const api = useMemo(
    () => (session && workspaceId ? assessmentApi(baseUrl, session, workspaceId) : null),
    [session, workspaceId],
  );
  const canManage =
    assessmentAccess(session, workspaceId).canManage &&
    Boolean(
      session &&
      workspaceId &&
      hasPermission(session, "CONTENT_READ", workspaceId) &&
      hasPermission(session, "CONTENT_AUTHOR", workspaceId),
    );
  const [readiness, setReadiness] = useState<PublicationReadiness | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const [conflict, setConflict] = useState(false);
  const [success, setSuccess] = useState<AssessmentPublication | null>(null);
  const [confirmOpen, setConfirmOpen] = useState(false);
  const [reloadKey, setReloadKey] = useState(0);
  const publicationId = useRef(createRequestId());
  const versions = useRef("");
  const scope = useRef("");
  const generation = useRef(0);
  const inFlight = useRef(false);
  useEffect(() => {
    let active = true;
    generation.current++;
    const nextScope = `${session?.user.id}:${workspaceId}:${assessment?.id}`;
    if (scope.current !== nextScope) {
      scope.current = nextScope;
      versions.current = "";
      publicationId.current = createRequestId();
      setSuccess(null);
    }
    inFlight.current = false;
    setLoading(true);
    setError("");
    setConflict(false);
    setConfirmOpen(false);
    setBusy(false);
    setReadiness(null);
    if (api && assessment)
      void api
        .readiness(assessment.id)
        .then((value) => {
          if (!active) return;
          const key = `${workspaceId}:${assessment.id}:${value.policyVersion}:${value.itemsVersion}`;
          if (versions.current !== key) {
            versions.current = key;
            publicationId.current = createRequestId();
          }
          setReadiness(value);
        })
        .catch((reason) => {
          if (active) setError(messageOf(reason));
        })
        .finally(() => {
          if (active) setLoading(false);
        });
    else setLoading(false);
    return () => {
      active = false;
      generation.current++;
    };
  }, [
    api,
    session?.user.id,
    workspaceId,
    assessment?.id,
    assessment?.policySnapshot.version,
    itemsRevision,
    reloadKey,
  ]);
  const canPublish =
    canManage &&
    !loading &&
    !busy &&
    !conflict &&
    Boolean(readiness && readiness.blockers.length === 0 && readiness.hasUnpublishedChanges);
  async function publish() {
    if (!api || !assessment || !readiness || !canPublish || inFlight.current) return;
    const token = generation.current;
    inFlight.current = true;
    setBusy(true);
    setError("");
    try {
      const publication = await api.publish(assessment.id, publicationId.current, {
        expectedPolicyVersion: readiness.policyVersion,
        expectedItemsVersion: readiness.itemsVersion,
      });
      if (token !== generation.current) return;
      setSuccess(publication);
      setConfirmOpen(false);
      publicationId.current = createRequestId();
      setReadiness({ ...readiness, latestPublication: publication, hasUnpublishedChanges: false });
      // A refresh failure must not turn a successful publish into an ambiguous retry.
      try {
        await onPublished();
      } catch {
        if (token === generation.current)
          setError("Đã phát hành, nhưng chưa tải lại được cấu hình. Vui lòng tải lại.");
      }
    } catch (reason) {
      if (token !== generation.current) return;
      setError(messageOf(reason));
      setConfirmOpen(false);
      if (reason instanceof ApiError) {
        if (reason.status === 409) setConflict(true);
        if (reason.status === 422)
          setReadiness({
            ...readiness,
            blockers: reason.fieldErrors.map((e) => ({
              code: e.code.replace(/^ASSESSMENT_/, "") as PublicationBlockerCode,
              field: e.field,
              message: e.message,
            })),
          });
      }
    } finally {
      if (token === generation.current) {
        inFlight.current = false;
        setBusy(false);
      }
    }
  }
  return {
    readiness,
    loading,
    error,
    busy,
    conflict,
    success,
    confirmOpen,
    setConfirmOpen,
    canManage,
    canPublish,
    publish,
    reload: () => setReloadKey((k) => k + 1),
  };
}
function messageOf(reason: unknown) {
  return reason instanceof Error ? reason.message : "Không thể kiểm tra đề. Vui lòng thử lại.";
}
