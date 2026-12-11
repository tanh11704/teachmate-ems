import { useState, useEffect } from "react";
import type { LoginSession } from "@teachmate/auth";
import {
  studentTenant,
  listGuardianLinks,
  createGuardianInvitation,
  revokeGuardianInvitation,
  revokeGuardianLink,
  type GuardianLinks,
} from "./api";
const base = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
export function useGuardianLinks(session: LoginSession) {
  const tenant = studentTenant(session);
  const [data, setData] = useState<GuardianLinks | null>(null),
    [loading, setLoading] = useState(true),
    [error, setError] = useState(""),
    [busy, setBusy] = useState(false),
    [notice, setNotice] = useState(""),
    [revision, setRevision] = useState(0);
  useEffect(() => {
    let active = true;
    setData(null);
    setError("");
    setLoading(true);
    if (!tenant) {
      setLoading(false);
      return;
    }
    void listGuardianLinks(base, session, tenant)
      .then((v) => {
        if (active) setData(v);
      })
      .catch((e: unknown) => {
        if (active) setError(e instanceof Error ? e.message : "Không thể tải liên kết.");
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [session, tenant, revision]);
  async function run(action: () => Promise<unknown>) {
    if (busy || !tenant) return false;
    setBusy(true);
    setError("");
    setNotice("");
    try {
      await action();
      setRevision((v) => v + 1);
      return true;
    } catch (e) {
      setError(e instanceof Error ? e.message : "Không thể cập nhật liên kết.");
      return false;
    } finally {
      setBusy(false);
    }
  }
  async function invite(email: string) {
    if (!tenant) return false;
    return run(async () => {
      const issued = await createGuardianInvitation(base, session, tenant, email);
      setNotice(
        `Đã gửi mã xác nhận riêng tới email phụ huynh. Hết hạn lúc ${new Date(issued.invitation.expiresAt).toLocaleString("vi-VN", { timeZone: "Asia/Ho_Chi_Minh" })}.`,
      );
    });
  }
  return {
    data,
    loading,
    error,
    busy,
    notice,
    allowed: !!tenant,
    refresh: () => setRevision((value) => value + 1),
    invite,
    revokeInvitation: (id: string) =>
      run(() => revokeGuardianInvitation(base, session, tenant!, id)),
    revokeLink: (id: string, reason: string) =>
      run(() => revokeGuardianLink(base, session, tenant!, id, reason)),
  };
}
