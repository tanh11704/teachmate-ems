import { useEffect, useState, type SyntheticEvent } from "react";
import type { LoginSession } from "@teachmate/auth";
import { useAuthSession } from "@teachmate/auth/react";
import { previewClassroom, joinClassroom, type JoinPreview, type Enrollment } from "./api";
import { pendingJoinCodeKey } from "./invitation";
const baseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
export function StudentClassrooms() {
  const session = useAuthSession()?.session;
  return <StudentJoinForm key={session?.user.id ?? "anonymous"} session={session ?? null} />;
}
function StudentJoinForm({ session }: { session: LoginSession | null }) {
  const tenantId = session?.user.memberships.find((item) =>
    item.roles.includes("STUDENT"),
  )?.workspaceId;
  const [code, setCode] = useState(
    () =>
      new URLSearchParams(window.location.search).get("code") ??
      window.sessionStorage.getItem(pendingJoinCodeKey) ??
      "",
  );
  useEffect(() => {
    window.sessionStorage.removeItem(pendingJoinCodeKey);
  }, []);
  const [preview, setPreview] = useState<JoinPreview | null>(null);
  const [enrollment, setEnrollment] = useState<Enrollment | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  async function submit(event: SyntheticEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!session || !tenantId) return;
    setBusy(true);
    setError("");
    setEnrollment(null);
    try {
      setPreview(await previewClassroom(baseUrl, session, tenantId, code.trim().toUpperCase()));
    } catch (reason) {
      setError(messageOf(reason));
    } finally {
      setBusy(false);
    }
  }
  async function confirm() {
    if (!session || !tenantId || !preview) return;
    setBusy(true);
    setError("");
    try {
      setEnrollment(
        await joinClassroom(
          baseUrl,
          session,
          tenantId,
          code.trim().toUpperCase(),
          preview.classroomId,
        ),
      );
      setPreview(null);
    } catch (reason) {
      setError(messageOf(reason));
    } finally {
      setBusy(false);
    }
  }
  return (
    <section className="border-line bg-paper w-full max-w-xl rounded-xl border p-6">
      <h1 className="text-2xl font-bold">Tham gia lớp học</h1>
      {!tenantId ? (
        <p role="alert">Bạn cần tư cách học sinh đang hoạt động để tham gia lớp.</p>
      ) : (
        <>
          <p className="text-muted mt-3">
            Nhập mã giáo viên chia sẻ hoặc mã trong lời mời, rồi xác nhận lớp học.
          </p>
          <form className="mt-5" onSubmit={(event) => void submit(event)}>
            <label htmlFor="join-code">Mã tham gia</label>
            <input
              className="border-line focus:border-brand mt-2 w-full rounded-md border p-3"
              id="join-code"
              value={code}
              onChange={(event) => {
                setCode(event.target.value);
                setPreview(null);
                setEnrollment(null);
                setError("");
              }}
              placeholder="ABCD2345"
              required
              pattern="[A-Za-z2-9]{8}"
              maxLength={8}
              disabled={busy}
            />
            <button
              className="bg-brand mt-4 rounded-md px-5 py-3 text-white disabled:opacity-60"
              disabled={busy}
              type="submit"
            >
              {busy ? "Đang xử lý…" : "Tìm lớp"}
            </button>
          </form>
          {preview && (
            <div className="border-line mt-6 rounded-md border p-4">
              <h2 className="text-xl font-semibold">{preview.name}</h2>
              <p>
                {preview.subject} {preview.gradeLevel}
              </p>
              <button
                className="bg-brand mt-4 rounded-md px-5 py-3 text-white disabled:opacity-60"
                type="button"
                disabled={busy}
                onClick={() => void confirm()}
              >
                Xác nhận tham gia
              </button>
            </div>
          )}
          {enrollment && (
            <p className="mt-5" role="status">
              Đã tham gia lớp. Thời điểm:{" "}
              {new Date(enrollment.joinedAt).toLocaleString("vi-VN", {
                timeZone: "Asia/Ho_Chi_Minh",
              })}
              . Bài kiểm tra bổ sung do giáo viên lựa chọn khi cần.
            </p>
          )}
          {error && (
            <p className="mt-5" role="alert">
              {error}
            </p>
          )}
        </>
      )}
    </section>
  );
}
function messageOf(reason: unknown) {
  return reason instanceof Error ? reason.message : "Không thể tham gia lớp. Vui lòng thử lại.";
}
