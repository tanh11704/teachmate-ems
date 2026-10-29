import { useEffect, useState } from "react";
import type { LoginSession } from "@teachmate/auth";
import { listLinkedChildren, parentTenant, revokeGuardianLink, type LinkedChild } from "./api";
const base = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
export function useLinkedChildren(session: LoginSession) {
  const tenant = parentTenant(session);
  const [data, setData] = useState<LinkedChild[]>([]),
    [loading, setLoading] = useState(true),
    [error, setError] = useState(""),
    [busy, setBusy] = useState(false),
    [revision, setRevision] = useState(0);
  useEffect(() => {
    let active = true;
    setData([]);
    setError("");
    setLoading(true);
    if (!tenant) {
      setLoading(false);
      return;
    }
    void listLinkedChildren(base, session, tenant)
      .then((v) => {
        if (active) setData(v);
      })
      .catch((e: unknown) => {
        if (active) setError(e instanceof Error ? e.message : "Không thể tải danh sách con.");
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [session, tenant, revision]);
  async function revoke(id: string, reason: string) {
    if (!tenant || busy) return false;
    setBusy(true);
    setError("");
    try {
      await revokeGuardianLink(base, session, tenant, id, reason);
      setData((v) => v.filter((c) => c.linkId !== id));
      setRevision((v) => v + 1);
      return true;
    } catch (e) {
      setError(e instanceof Error ? e.message : "Không thể hủy liên kết.");
      return false;
    } finally {
      setBusy(false);
    }
  }
  return {
    data,
    loading,
    error,
    busy,
    revoke,
    allowed: !!tenant,
    refresh: () => setRevision((v) => v + 1),
  };
}
