import { useEffect, useRef, useState } from "react";
import { ApiError } from "@teachmate/api-client";
import { updateAccountDisplayName, type LoginSession } from "@teachmate/auth";
import { useAuthSession } from "@teachmate/auth/react";
import { previewClassroom, joinClassroom, type JoinPreview, type Enrollment } from "./api";
import { extractJoinCode, pendingJoinCodeKey } from "./invitation";
const baseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
export function useStudentEnrollment(
  session: LoginSession | null,
  onJoined: (classroom: JoinPreview) => void,
  initialCode = "",
) {
  const auth = useAuthSession();
  const tenantId = session?.user.memberships.find((item) =>
    item.roles.includes("STUDENT"),
  )?.workspaceId;
  const [code, setCode] = useState(initialCode);
  const [preview, setPreview] = useState<JoinPreview | null>(null);
  const [enrollment, setEnrollment] = useState<Enrollment | null>(null);
  const [joinedClass, setJoinedClass] = useState<JoinPreview | null>(null);
  const [knownName, setKnownName] = useState(session?.user.displayName ?? "");
  const [displayName, setDisplayName] = useState(knownName);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [codeInvalid, setCodeInvalid] = useState(false);
  const [nameWarning, setNameWarning] = useState("");
  const serial = useRef(0);
  function fail(reason: unknown) {
    setError(messageOf(reason));
    setCodeInvalid(isCodeError(reason));
  }
  const autoDone = useRef("");
  const autoRequest = useRef<{ key: string; promise: Promise<JoinPreview> } | null>(null);
  const autoKey = `${session?.user.id}:${tenantId}:${initialCode}`;
  useEffect(() => {
    window.sessionStorage.removeItem(pendingJoinCodeKey);
    // The invite code has been consumed; a reload must not offer to confirm it again.
    const url = new URL(window.location.href);
    if (url.searchParams.has("code")) {
      url.searchParams.delete("code");
      window.history.replaceState(window.history.state, "", url);
    }
    if (!initialCode || !session || !tenantId || autoDone.current === autoKey) return;
    let active = true;
    const requestId = ++serial.current;
    setBusy(true);
    setError("");
    setCodeInvalid(false);
    if (autoRequest.current?.key !== autoKey)
      autoRequest.current = {
        key: autoKey,
        promise: previewClassroom(baseUrl, session, tenantId, initialCode),
      };
    void autoRequest.current.promise
      .then((item) => {
        if (active && serial.current === requestId) {
          setPreview(item);
          autoDone.current = autoKey;
        }
      })
      .catch((reason: unknown) => {
        if (active && serial.current === requestId) {
          fail(reason);
          autoDone.current = autoKey;
        }
      })
      .finally(() => {
        if (active && serial.current === requestId) setBusy(false);
      });
    return () => {
      active = false;
    };
  }, [initialCode, session, tenantId, autoKey]);
  async function submit() {
    if (!session || !tenantId || busy) return;
    autoDone.current = autoKey;
    const normalized = extractJoinCode(code);
    setCode(normalized);
    if (!/^[A-Z2-9]{8}$/.test(normalized)) {
      setError("Mã tham gia gồm 8 chữ cái hoặc chữ số. Bạn cũng có thể dán liên kết mời.");
      setCodeInvalid(true);
      return;
    }
    const requestId = ++serial.current;
    setBusy(true);
    setError("");
    setCodeInvalid(false);
    setEnrollment(null);
    setJoinedClass(null);
    setPreview(null);
    try {
      const item = await previewClassroom(baseUrl, session, tenantId, normalized);
      if (serial.current === requestId) setPreview(item);
    } catch (reason) {
      if (serial.current === requestId) fail(reason);
    } finally {
      if (serial.current === requestId) setBusy(false);
    }
  }
  // Joining is the primary action and the optional name must never block it: join first, then save
  // the name best-effort. A failed join leaves the profile untouched.
  async function confirm() {
    if (!session || !tenantId || !preview || busy) return;
    setBusy(true);
    setError("");
    setCodeInvalid(false);
    setNameWarning("");
    try {
      const result = await joinClassroom(
        baseUrl,
        session,
        tenantId,
        extractJoinCode(code),
        preview.classroomId,
      );
      setEnrollment(result);
      setJoinedClass(preview);
      setPreview(null);
      onJoined(preview);
    } catch (reason) {
      fail(reason);
      setBusy(false);
      return;
    }
    await saveName();
    setBusy(false);
  }
  async function saveName() {
    const name = displayName.trim();
    if (!session || !name || name === knownName) return;
    try {
      const user = await updateAccountDisplayName(baseUrl, session, name);
      setKnownName(user.displayName ?? name);
      setNameWarning("");
      void auth?.reloadSession().catch(() => undefined);
    } catch (reason) {
      setNameWarning(
        reason instanceof Error && reason.message
          ? `Bạn đã vào lớp, nhưng chưa lưu được tên hiển thị: ${reason.message}`
          : "Bạn đã vào lớp, nhưng chưa lưu được tên hiển thị.",
      );
    }
  }
  async function retryName() {
    if (busy) return;
    setBusy(true);
    await saveName();
    setBusy(false);
  }
  function changeCode(value: string) {
    serial.current++;
    autoDone.current = autoKey;
    setCode(extractJoinCode(value));
    setPreview(null);
    setEnrollment(null);
    setJoinedClass(null);
    setError("");
    setCodeInvalid(false);
    setNameWarning("");
    setBusy(false);
  }
  return {
    tenantId,
    code,
    changeCode,
    preview,
    enrollment,
    joinedClass,
    busy,
    error,
    codeInvalid,
    submit,
    confirm,
    knownName,
    displayName,
    setDisplayName,
    nameWarning,
    retryName,
  };
}
// Only a wrong/expired code or malformed input is the field's fault; full/archived classes are not.
function isCodeError(reason: unknown) {
  return (
    reason instanceof ApiError &&
    ["CLASSROOM_JOIN_CODE_INVALID", "VALIDATION_ERROR"].includes(reason.code)
  );
}
function messageOf(reason: unknown) {
  return reason instanceof Error ? reason.message : "Không thể tham gia lớp. Vui lòng thử lại.";
}
