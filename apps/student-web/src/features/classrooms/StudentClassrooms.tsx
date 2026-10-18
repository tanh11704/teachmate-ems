import { useState } from "react";
import { StudentDisplayName } from "./StudentDisplayName";
import { MyClassrooms } from "./MyClassrooms";
import type { LoginSession } from "@teachmate/auth";
import { useAuthSession } from "@teachmate/auth/react";
import { useStudentEnrollment } from "./useStudentEnrollment";
export function StudentClassrooms() {
  const session = useAuthSession()?.session;
  const [revision, setRevision] = useState(0);
  return (
    <div className="w-full max-w-2xl space-y-6">
      {session && <StudentDisplayName key={session.user.id} session={session} />}
      {session && <MyClassrooms key={session.user.id} session={session} revision={revision} />}
      <StudentJoinForm
        key={session?.user.id ?? "anonymous"}
        session={session ?? null}
        onJoined={() => setRevision((value) => value + 1)}
      />
    </div>
  );
}
function StudentJoinForm({
  session,
  onJoined,
}: {
  session: LoginSession | null;
  onJoined: () => void;
}) {
  const { tenantId, code, changeCode, preview, enrollment, busy, error, submit, confirm } =
    useStudentEnrollment(session, onJoined);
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
          <form
            className="mt-5"
            onSubmit={(event) => {
              event.preventDefault();
              void submit();
            }}
          >
            <label htmlFor="join-code">Mã tham gia</label>
            <input
              className="border-line focus:border-brand mt-2 w-full rounded-md border p-3"
              id="join-code"
              value={code}
              onChange={(event) => changeCode(event.target.value)}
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
              {enrollment.statusChangedAt
                ? "Đã quay lại lớp lúc: "
                : "Đã tham gia lớp lần đầu lúc: "}
              {new Date(enrollment.statusChangedAt ?? enrollment.joinedAt).toLocaleString("vi-VN", {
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
