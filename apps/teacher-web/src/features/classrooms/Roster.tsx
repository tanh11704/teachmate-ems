import { useState } from "react";
import { hasPermission } from "@teachmate/auth/react";
import type { LoginSession } from "@teachmate/auth";
import { useClassroomRoster } from "./useClassroomRoster";
type RosterProps = { session: LoginSession; tenantId: string; classroomId: string };
export function Roster(props: RosterProps) {
  const [open, setOpen] = useState(false);
  return (
    <details
      className="border-line mt-4 border-t pt-4"
      onToggle={(event) => setOpen(event.currentTarget.open)}
    >
      <summary className="cursor-pointer font-semibold">Danh sách học sinh</summary>
      {open && (
        <RosterContent
          key={`${props.tenantId}:${props.classroomId}:${props.session.user.id}`}
          {...props}
        />
      )}
    </details>
  );
}
export function RosterContent({ session, tenantId, classroomId }: RosterProps) {
  const { data, page, error, loading, refresh, nextPage, previousPage, remove, restore, removing } =
    useClassroomRoster(session, tenantId, classroomId);
  return (
    <>
      <p className="text-muted mt-2 text-sm">
        Tên do học sinh tự khai. Email đã che giúp đối chiếu tài khoản, không xác minh danh tính và
        có thể trùng.
      </p>
      <button className="text-brand mt-3" type="button" disabled={loading} onClick={refresh}>
        Làm mới
      </button>
      {loading ? (
        <p role="status">Đang tải học sinh…</p>
      ) : error ? (
        <p role="alert">{error}</p>
      ) : !data || data.items.length === 0 ? (
        <p className="text-muted mt-2">Chưa có học sinh trong trang này.</p>
      ) : (
        <ul className="mt-3 space-y-2">
          {data.items.map((student) => (
            <li className="break-words text-sm" key={student.id}>
              <strong>{student.studentDisplayName || "Chưa cập nhật tên"}</strong>
              {(student.studentEmail || student.studentMaskedEmail) && (
                <span> · {student.studentEmail || student.studentMaskedEmail}</span>
              )}{" "}
              ·{" "}
              {student.status === "ACTIVE"
                ? "Đang tham gia"
                : student.status === "REMOVED"
                  ? "Đã gỡ khỏi lớp"
                  : "Đã rời lớp"}{" "}
              · Tham gia lần đầu lúc{" "}
              {new Date(student.joinedAt).toLocaleString("vi-VN", { timeZone: "Asia/Ho_Chi_Minh" })}
              {student.status === "ACTIVE" && student.statusChangedAt && (
                <span>
                  {" "}
                  · Quay lại lúc{" "}
                  {new Date(student.statusChangedAt).toLocaleString("vi-VN", {
                    timeZone: "Asia/Ho_Chi_Minh",
                  })}
                </span>
              )}
              {student.status === "ACTIVE" &&
                hasPermission(session, "CLASSROOM_MANAGE", tenantId) && (
                  <button
                    className="text-brand ml-2"
                    type="button"
                    disabled={Boolean(removing)}
                    onClick={() => void remove(student)}
                  >
                    {removing === student.id ? "Đang gỡ…" : "Gỡ khỏi lớp"}
                  </button>
                )}
              {student.status === "REMOVED" &&
                hasPermission(session, "CLASSROOM_MANAGE", tenantId) && (
                  <button
                    className="text-brand ml-2"
                    type="button"
                    disabled={Boolean(removing)}
                    onClick={() => void restore(student)}
                  >
                    {removing === student.id ? "Đang khôi phục…" : "Khôi phục vào lớp"}
                  </button>
                )}
            </li>
          ))}
        </ul>
      )}
      <div className="mt-3 flex flex-wrap items-center gap-3" aria-label="Phân trang học sinh">
        <button
          className="text-brand disabled:opacity-50"
          type="button"
          disabled={loading || page === 0}
          onClick={previousPage}
        >
          Trang trước
        </button>
        <span>
          Trang {page + 1}
          {data && ` · ${data.totalItems} học sinh`}
        </span>
        <button
          className="text-brand disabled:opacity-50"
          type="button"
          disabled={loading || !data?.hasNext}
          onClick={nextPage}
        >
          Trang sau
        </button>
      </div>
    </>
  );
}
