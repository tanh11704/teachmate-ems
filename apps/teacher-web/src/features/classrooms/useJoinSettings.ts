import { useEffect, useState } from "react";
import type { LoginSession } from "@teachmate/auth";
import {
  configureJoin,
  getJoinSettings,
  rotateJoinCode,
  type JoinSettings,
  type JoinPolicy,
} from "./api";
const baseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
export function useJoinSettings(
  session: LoginSession,
  tenantId: string,
  classroomId: string,
  onCodeChange: (code: string) => void,
) {
  const [settings, setSettings] = useState<JoinSettings | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");
  useEffect(() => {
    let active = true;
    void getJoinSettings(baseUrl, session, tenantId, classroomId)
      .then((value) => {
        if (active) setSettings(value);
      })
      .catch((reason: unknown) => {
        if (active) setError(messageOf(reason));
      });
    return () => {
      active = false;
    };
  }, [session, tenantId, classroomId]);
  async function savePolicy(policy: JoinPolicy) {
    setBusy(true);
    setError("");
    setMessage("");
    try {
      setSettings(await configureJoin(baseUrl, session, tenantId, classroomId, policy));
      setMessage("Đã lưu điều kiện tham gia.");
    } catch (reason) {
      setError(messageOf(reason));
    } finally {
      setBusy(false);
    }
  }
  async function rotate() {
    if (!window.confirm("Đổi mã tham gia? Mã cũ sẽ ngừng hoạt động ngay.")) return;
    setBusy(true);
    setError("");
    setMessage("");
    try {
      const value = await rotateJoinCode(baseUrl, session, tenantId, classroomId);
      setSettings(value);
      onCodeChange(value.joinCode);
      setMessage("Đã đổi mã. Hãy chia sẻ lại lời mời cho học sinh.");
    } catch (reason) {
      setError(messageOf(reason));
    } finally {
      setBusy(false);
    }
  }
  return { settings, busy, error, message, savePolicy, rotate };
}
function messageOf(reason: unknown) {
  return reason instanceof Error ? reason.message : "Không thể cập nhật điều kiện tham gia.";
}
