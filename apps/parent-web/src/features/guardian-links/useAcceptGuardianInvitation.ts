import { useState } from "react";
import type { LoginSession } from "@teachmate/auth";
import { acceptGuardianInvitation, parentTenant, type LinkedChild } from "./api";
const base = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
export function useAcceptGuardianInvitation(session: LoginSession | null) {
  const [busy, setBusy] = useState(false),
    [error, setError] = useState(""),
    [child, setChild] = useState<LinkedChild | null>(null);
  const tenant = session ? parentTenant(session) : undefined;
  async function accept(secret: string) {
    if (!session || !tenant || busy) return false;
    setBusy(true);
    setError("");
    try {
      setChild(await acceptGuardianInvitation(base, session, tenant, secret));
      return true;
    } catch (e) {
      setError(e instanceof Error ? e.message : "Không thể xác nhận liên kết.");
      return false;
    } finally {
      setBusy(false);
    }
  }
  return { busy, error, child, accept, allowed: !!tenant };
}
