import { useRef, useState } from "react";
import { AnimatePresence } from "framer-motion";
import { hasPermission } from "@teachmate/auth/react";
import type { LoginSession } from "@teachmate/auth";
import { Button, ConfirmDialog } from "@teachmate/ui";
import type { Classroom, ClassroomStudent } from "./api";
import { SchoolGuardianInviteDialog } from "../guardian-links/SchoolGuardianInviteDialog";
import { useClassroomRoster } from "./useClassroomRoster";
import { StudentTwinPanel } from "../analytics/StudentTwinPanel";
import { ChartIcon } from "../analytics/icons";
import { ReportDialog, type ReportTarget } from "../abuse-reports/ReportDialog";
type RosterProps = {
  session: LoginSession;
  tenantId: string;
  classroomId: string;
  summary?: Classroom;
  /** Per-class management right; defaults to the workspace permission. */
  canManage?: boolean;
  onChanged?: () => void;
};
export function Roster(props: RosterProps) {
  const [open, setOpen] = useState(false);
  return (
    <details
      className="border-line mt-4 border-t pt-4"
      onToggle={(event) => setOpen(event.currentTarget.open)}
    >
      <summary className="hover:text-brand cursor-pointer rounded-md font-semibold">
        Danh sách học sinh
      </summary>
      {open && (
        <RosterContent
          key={`${props.tenantId}:${props.classroomId}:${props.session.user.id}`}
          {...props}
        />
      )}
    </details>
  );
}
export function RosterContent({
  session,
  tenantId,
  classroomId,
  summary,
  canManage: canManageClass,
  onChanged,
}: RosterProps) {
  const { data, page, error, loading, refresh, nextPage, previousPage, remove, restore, removing } =
    useClassroomRoster(session, tenantId, classroomId, onChanged);
  const [action, setAction] = useState<{ student: ClassroomStudent; restore: boolean } | null>(
    null,
  );
  const [inviteStudent, setInviteStudent] = useState<ClassroomStudent | null>(null);
  const [reportTarget, setReportTarget] = useState<ReportTarget | null>(null);
  const [twinSelection, setTwinSelection] = useState<{
    student: ClassroomStudent;
    scope: string;
  } | null>(null);
  const refreshRef = useRef<HTMLButtonElement>(null);
  const scope = `${tenantId}:${classroomId}:${session.user.id}`;
  const canReadTwin = hasPermission(session, "LEARNER_ANALYTICS_READ", tenantId);
  const twinStudent = canReadTwin && twinSelection?.scope === scope ? twinSelection.student : null;
  const canInvite = hasPermission(session, "GUARDIAN_LINK_SCHOOL_INVITE", tenantId);
  const canManage =
    hasPermission(session, "CLASSROOM_MANAGE", tenantId) &&
    (canManageClass ?? summary?.canManage ?? true);
  const active = data?.items.filter((item) => item.status === "ACTIVE") ?? [];
  const inactive = data?.items.filter((item) => item.status !== "ACTIVE") ?? [];
  function rows(items: ClassroomStudent[]) {
    return (
      <div
        className="mt-4 overflow-x-auto"
        role="region"
        aria-label="Danh sách học sinh"
        tabIndex={0}
      >
        {/* Below `sm` each row renders as a labelled card; the table semantics stay unchanged. */}
        <table className="block w-full text-left text-sm sm:table">
          <thead className="text-muted border-line hidden border-b sm:table-header-group">
            <tr>
              {["Tên", "Email / định danh", "Trạng thái", "Thời điểm", "Thao tác"].map((label) => (
                <th key={label} scope="col" className="px-3 py-3 font-semibold">
                  {label}
                </th>
              ))}
            </tr>
          </thead>
          <tbody className="block space-y-3 sm:table-row-group sm:space-y-0">
            {items.map((student) => (
              <tr
                key={student.id}
                className="border-line block rounded-lg border p-3 align-top sm:table-row sm:rounded-none sm:border-0 sm:border-b sm:p-0"
              >
                <th
                  scope="row"
                  className="block text-base font-semibold sm:table-cell sm:min-w-36 sm:px-3 sm:py-4 sm:text-sm"
                >
                  {student.studentDisplayName || "Chưa cập nhật tên"}
                </th>
                <td data-label="Email / định danh" className={`${cell} wrap-break-word`}>
                  {student.studentEmail || student.studentMaskedEmail || "Chưa có định danh"}
                </td>
                <td data-label="Trạng thái" className={cell}>
                  {student.status === "ACTIVE"
                    ? "Đang học"
                    : student.status === "REMOVED"
                      ? "Đã gỡ"
                      : "Đã rời"}
                </td>
                <td data-label="Thời điểm" className={`${cell} sm:min-w-44`}>
                  <p>Tham gia lần đầu lúc {date(student.joinedAt)}</p>
                  {!!student.periods?.length && (
                    <ol aria-label="Lịch sử tham gia" className="text-muted mt-2 space-y-1">
                      {student.periods.map((period, index) => (
                        <li key={`${period.startedAt}-${index}`}>
                          {period.endedAt
                            ? `Từ ${date(period.startedAt)} đến ${date(period.endedAt)} · ${period.endStatus === "REMOVED" ? "Đã gỡ" : "Đã rời"}`
                            : `Từ ${date(period.startedAt)} đến nay`}
                        </li>
                      ))}
                    </ol>
                  )}
                  {student.status === "ACTIVE" && student.statusChangedAt && (
                    <p className="text-muted mt-1">Quay lại lúc {date(student.statusChangedAt)}</p>
                  )}
                </td>
                <td className="block pt-3 empty:hidden sm:table-cell sm:px-3 sm:py-4">
                  {canReadTwin && student.studentId && (
                    <Button
                      type="button"
                      className={`${rowAction} inline-flex items-center gap-1.5`}
                      onClick={(event) => {
                        event.currentTarget.focus();
                        setTwinSelection({ student, scope });
                      }}
                    >
                      <ChartIcon className="size-4 shrink-0" />
                      Hồ sơ tiến triển
                    </Button>
                  )}
                  {student.studentId && student.studentId !== session.user.id && (
                    <Button
                      type="button"
                      className={rowAction}
                      onClick={() =>
                        setReportTarget({
                          id: student.studentId!,
                          name: student.studentDisplayName || "Học sinh chưa cập nhật tên",
                        })
                      }
                    >
                      Báo cáo
                    </Button>
                  )}
                  {canInvite && student.status === "ACTIVE" && (
                    <button
                      className="action-link text-brand mb-3 block"
                      type="button"
                      onClick={() => setInviteStudent(student)}
                    >
                      Mời phụ huynh
                    </button>
                  )}
                  {canManage &&
                    (student.status === "ACTIVE" ? (
                      <button
                        className="bg-danger-soft text-danger enabled:hover:bg-danger whitespace-nowrap rounded-md px-3 py-2 font-semibold enabled:hover:text-white disabled:opacity-50"
                        type="button"
                        disabled={Boolean(removing)}
                        onClick={() => setAction({ student, restore: false })}
                      >
                        Gỡ khỏi lớp
                      </button>
                    ) : student.status === "REMOVED" ? (
                      <button
                        className="action-link text-brand whitespace-nowrap"
                        type="button"
                        disabled={Boolean(removing) || summary?.status === "ARCHIVED"}
                        onClick={() => setAction({ student, restore: true })}
                      >
                        Khôi phục vào lớp
                      </button>
                    ) : null)}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    );
  }
  return (
    <>
      {summary?.status === "ARCHIVED" && (
        <p className="text-muted mb-3 text-sm">
          Lớp đã lưu trữ — danh sách giữ nguyên lịch sử, không cấp quyền truy cập.
        </p>
      )}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <p className="font-semibold">
          {summary
            ? `Đang học: ${summary.activeEnrollmentCount ?? "—"}/${summary.capacity ?? "không giới hạn"}`
            : "Danh sách học sinh"}
        </p>
        <button
          className="action-link text-brand text-sm"
          type="button"
          ref={refreshRef}
          disabled={loading}
          onClick={() => {
            refresh();
            onChanged?.();
          }}
        >
          Làm mới
        </button>
      </div>
      <p className="text-muted mt-2 text-sm">
        Tên do học sinh tự khai. Email đã che giúp đối chiếu tài khoản, không xác minh danh tính và
        có thể trùng.
      </p>
      {error && (
        <p role="alert" className="bg-danger-soft text-danger mt-3 rounded-md p-3">
          {error}
        </p>
      )}
      {loading ? (
        <p role="status" className="mt-4">
          Đang tải học sinh…
        </p>
      ) : !data?.totalItems ? (
        <p className="text-muted mt-4">Lớp chưa có học sinh.</p>
      ) : (
        <>
          {active.length ? (
            rows(active)
          ) : (
            <p className="text-muted mt-4">Không có học sinh đang học trên trang này.</p>
          )}
          {inactive.length > 0 && (
            <details className="border-line mt-5 border-t pt-4">
              <summary className="text-muted hover:text-ink cursor-pointer rounded-md font-semibold">
                Đã rời / đã gỡ ({inactive.length})
              </summary>
              {rows(inactive)}
            </details>
          )}
        </>
      )}
      {data && data.totalPages > 1 && (
        <nav className="mt-4 flex flex-wrap items-center gap-3" aria-label="Phân trang học sinh">
          <button
            className="action-link text-brand"
            type="button"
            disabled={loading || page === 0}
            onClick={previousPage}
          >
            Trang trước
          </button>
          <span>
            Trang {page + 1}/{data.totalPages}
          </span>
          <button
            className="action-link text-brand"
            type="button"
            disabled={loading || !data.hasNext}
            onClick={nextPage}
          >
            Trang sau
          </button>
        </nav>
      )}
      <AnimatePresence>
        {reportTarget && (
          <ReportDialog
            key={`report:${reportTarget.id}`}
            token={session.accessToken}
            targets={[reportTarget]}
            fixed
            onClose={() => setReportTarget(null)}
          />
        )}
        {inviteStudent && (
          <SchoolGuardianInviteDialog
            key={inviteStudent.id}
            session={session}
            tenantId={tenantId}
            classroomId={classroomId}
            enrollmentId={inviteStudent.id}
            studentName={inviteStudent.studentDisplayName ?? null}
            onClose={() => setInviteStudent(null)}
          />
        )}
        {action && (
          <ConfirmDialog
            title={action.restore ? "Khôi phục học sinh?" : "Gỡ học sinh khỏi lớp?"}
            description={`${action.student.studentDisplayName || "Học sinh chưa cập nhật tên"} · ${action.student.studentEmail || action.student.studentMaskedEmail || "Chưa có định danh"}. ${action.restore ? "Học sinh sẽ trở lại danh sách đang học nếu lớp còn chỗ." : "Học sinh chỉ quay lại khi giáo viên khôi phục."}`}
            confirmLabel={action.restore ? "Khôi phục" : "Gỡ khỏi lớp"}
            warning={!action.restore}
            busy={Boolean(removing)}
            onCancel={() => setAction(null)}
            onConfirm={() =>
              void (action.restore ? restore(action.student) : remove(action.student)).then(
                (success) => {
                  if (success) setAction(null);
                },
              )
            }
          />
        )}
      </AnimatePresence>
      <AnimatePresence key={scope}>
        {twinStudent && (
          <StudentTwinPanel
            key={twinStudent.id}
            session={session}
            tenantId={tenantId}
            classroomId={classroomId}
            classroomName={summary?.name}
            enrollmentId={twinStudent.id}
            rosterName={twinStudent.studentDisplayName}
            fallbackFocusRef={refreshRef}
            onClose={() => setTwinSelection(null)}
          />
        )}
      </AnimatePresence>
    </>
  );
}
const rowAction =
  "text-brand focus-visible:ring-brand/30 hover:bg-brand-soft mb-2 w-full rounded-md px-3 py-2 text-start font-semibold focus-visible:ring-4 sm:w-auto";

const cell =
  "mt-2 block before:block before:text-xs before:text-muted before:content-[attr(data-label)] sm:mt-0 sm:table-cell sm:px-3 sm:py-4 sm:before:content-none";
function date(value: string) {
  return new Date(value).toLocaleString("vi-VN", { timeZone: "Asia/Ho_Chi_Minh" });
}
