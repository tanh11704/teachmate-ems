import { useState } from "react";
import { updateAccountDisplayName, type LoginSession } from "@teachmate/auth";
import { useAuthSession } from "@teachmate/auth/react";
const baseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
export function useStudentDisplayName(session: LoginSession) {
  const auth = useAuthSession();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");
  async function saveName(value: string) {
    const name = value.trim();
    if (!name) {
      setError("Vui lòng nhập tên hiển thị.");
      return;
    }
    setBusy(true);
    setError("");
    setMessage("");
    try {
      await updateAccountDisplayName(baseUrl, session, name);
      await auth?.reloadSession();
      setMessage("Đã lưu tên hiển thị.");
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : "Không thể lưu tên hiển thị.");
    } finally {
      setBusy(false);
    }
  }
  return { busy, error, message, saveName };
}
