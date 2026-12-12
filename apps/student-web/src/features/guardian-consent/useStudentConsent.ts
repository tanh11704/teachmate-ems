import { useEffect, useState } from "react";
import type { LoginSession } from "@teachmate/auth";
import {
  declareStudentAgeGroup,
  disputeStudentConsent,
  getStudentConsent,
  studentConsentTenant,
  type StudentConsentView,
} from "./api";

const base = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";

export function useStudentConsent(session: LoginSession) {
  const tenant = studentConsentTenant(session);
  const [data, setData] = useState<StudentConsentView | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState("");
  const [actionError, setActionError] = useState("");
  const [notice, setNotice] = useState("");
  const [busy, setBusy] = useState(false);
  const [revision, setRevision] = useState(0);

  useEffect(() => {
    let active = true;
    setLoadError("");
    setLoading(true);
    if (!tenant) {
      setData(null);
      setLoading(false);
      return;
    }

    void getStudentConsent(base, session, tenant)
      .then((view) => {
        if (active) setData(view);
      })
      .catch((error: unknown) => {
        if (active) {
          setLoadError(
            error instanceof Error ? error.message : "Không thể tải trạng thái đồng ý dữ liệu.",
          );
        }
      })
      .finally(() => {
        if (active) setLoading(false);
      });

    return () => {
      active = false;
    };
  }, [session, tenant, revision]);

  async function saveAgeGroup(ageGroupCode: string) {
    if (!tenant || !data?.policy || busy) return false;
    setBusy(true);
    setActionError("");
    setNotice("");
    try {
      const updated = await declareStudentAgeGroup(
        base,
        session,
        tenant,
        data.policy.id,
        ageGroupCode,
      );
      setData(updated);
      setNotice("Đã lưu nhóm tuổi theo chính sách hiện hành.");
      return true;
    } catch (error: unknown) {
      setActionError(error instanceof Error ? error.message : "Không thể lưu nhóm tuổi.");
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
      await disputeStudentConsent(base, session, tenant, consentId, reason);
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
    loadError,
    actionError,
    notice,
    busy,
    clearActionFeedback: () => {
      setActionError("");
      setNotice("");
    },
    reload: () => setRevision((v) => v + 1),
    saveAgeGroup,
    dispute,
  };
}
