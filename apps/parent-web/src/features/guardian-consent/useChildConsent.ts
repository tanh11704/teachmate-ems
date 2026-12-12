import { useEffect, useRef, useState } from "react";
import { ApiError } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
import {
  disputeGuardianConsent,
  getChildConsent,
  grantGuardianConsent,
  parentConsentTenant,
  withdrawGuardianConsent,
  type ChildConsentView,
  type ProcessingPurpose,
} from "./api";

const base = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";

export function useChildConsent(session: LoginSession, studentId: string | undefined) {
  const tenant = parentConsentTenant(session);
  const [data, setData] = useState<ChildConsentView | null>(null);
  const [loading, setLoading] = useState(true);
  const [denied, setDenied] = useState(false);
  const [loadError, setLoadError] = useState("");
  const [actionError, setActionError] = useState("");
  const [notice, setNotice] = useState("");
  const [busy, setBusy] = useState(false);
  const [revision, setRevision] = useState(0);
  const grantKey = useRef<{ signature: string; key: string } | null>(null);

  useEffect(() => {
    let active = true;
    setDenied(false);
    setLoadError("");
    setLoading(true);

    if (!tenant || !studentId) {
      setData(null);
      setDenied(true);
      setLoading(false);
      return;
    }

    void getChildConsent(base, session, tenant, studentId)
      .then((view) => {
        if (active) setData(view);
      })
      .catch((error: unknown) => {
        if (!active) return;
        if (error instanceof ApiError && (error.status === 404 || error.status === 403)) {
          setDenied(true);
          return;
        }
        setLoadError(
          error instanceof Error ? error.message : "Không thể tải thông tin đồng ý của học sinh.",
        );
      })
      .finally(() => {
        if (active) setLoading(false);
      });

    return () => {
      active = false;
    };
  }, [session, tenant, studentId, revision]);

  async function grant(purposes: ProcessingPurpose[], relationshipAssertion: boolean) {
    if (!tenant || !studentId || !data?.policy || busy) return false;
    const sorted = [...purposes].sort();
    const signature = `${data.policy.id}:${sorted.join(",")}`;
    if (grantKey.current?.signature !== signature) {
      grantKey.current = { signature, key: crypto.randomUUID() };
    }
    setBusy(true);
    setActionError("");
    setNotice("");
    try {
      await grantGuardianConsent(
        base,
        session,
        tenant,
        studentId,
        { policyId: data.policy.id, purposes: sorted, relationshipAssertion },
        grantKey.current.key,
      );
      grantKey.current = null;
      setNotice("Đã lưu xác nhận đồng ý của người giám hộ.");
      setRevision((v) => v + 1);
      return true;
    } catch (error: unknown) {
      if (error instanceof ApiError && error.code === "IDEMPOTENCY_KEY_REUSED") {
        grantKey.current = null;
      }
      setActionError(error instanceof Error ? error.message : "Không thể lưu xác nhận đồng ý.");
      return false;
    } finally {
      setBusy(false);
    }
  }

  async function withdraw(consentId: string, reason: string) {
    if (!tenant || busy) return false;
    setBusy(true);
    setActionError("");
    setNotice("");
    try {
      await withdrawGuardianConsent(base, session, tenant, consentId, reason);
      setNotice("Đã thu hồi đồng ý xử lý dữ liệu.");
      setRevision((v) => v + 1);
      return true;
    } catch (error: unknown) {
      setActionError(error instanceof Error ? error.message : "Không thể thu hồi đồng ý.");
      return false;
    } finally {
      setBusy(false);
    }
  }

  async function dispute(consentId: string, reason: string) {
    if (!tenant || busy) return false;
    setBusy(true);
    setActionError("");
    setNotice("");
    try {
      await disputeGuardianConsent(base, session, tenant, consentId, reason);
      setNotice("Đã ghi nhận tranh chấp. Quyền đồng ý này đã mất hiệu lực ngay.");
      setRevision((v) => v + 1);
      return true;
    } catch (error: unknown) {
      setActionError(error instanceof Error ? error.message : "Không thể gửi tranh chấp.");
      return false;
    } finally {
      setBusy(false);
    }
  }

  return {
    allowed: Boolean(tenant),
    data,
    loading,
    denied,
    loadError,
    actionError,
    notice,
    busy,
    clearActionFeedback: () => {
      setActionError("");
      setNotice("");
    },
    reload: () => setRevision((v) => v + 1),
    grant,
    withdraw,
    dispute,
  };
}
