import { useState } from "react";
import type { LoginSession } from "@teachmate/auth";
import { createSchoolGuardianInvitation } from "./api";
export function useSchoolGuardianInvitation(
  session: LoginSession,
  tenant: string,
  classroom: string,
  enrollment: string,
) {
  const [busy, setBusy] = useState(false),
    [error, setError] = useState(""),
    [expiresAt, setExpiresAt] = useState("");
  async function invite(email: string) {
    if (busy) return;
    setBusy(true);
    setError("");
    try {
      const issued = await createSchoolGuardianInvitation(
        import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080",
        session,
        tenant,
        classroom,
        enrollment,
        email,
      );
      setExpiresAt(issued.invitation.expiresAt);
    } catch (e) {
      setError(e instanceof Error ? e.message : "Không thể gửi lời mời phụ huynh.");
    } finally {
      setBusy(false);
    }
  }
  return { busy, error, expiresAt, invite };
}
