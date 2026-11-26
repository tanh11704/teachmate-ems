import { useMemo, useState } from "react";
import { AnimatePresence } from "framer-motion";
import type { LoginSession } from "@teachmate/auth";
import { ConfirmDialog } from "@teachmate/ui";
import type { StudentGroupMember } from "./api";
import { useStudentGroupDetail } from "./useStudentGroupDetail";
import { ArrowLeftIcon, PlusIcon, UserMinusIcon, UsersIcon } from "./groupIcons";

type Props = {
  session: LoginSession;
  tenantId: string;
  classroomId: string;
  groupId: string;
  fallbackName?: string;
  writable: boolean;
  onChanged: () => void;
  onBack: () => void;
};

const MAX_ADD = 100;

export function StudentGroupDetail(props: Props) {
  const { session, tenantId, classroomId, groupId, writable, onChanged, onBack } = props;
  const state = useStudentGroupDetail(session, tenantId, classroomId, groupId, writable, onChanged);
  const [confirm, setConfirm] = useState<StudentGroupMember | null>(null);
  const group = state.group;
  const members = group?.members ?? [];
  const name = group?.name ?? props.fallbackName ?? "Nhóm học sinh";

  return (
    <section aria-labelledby="student-group-heading">
      <button
        type="button"
        className="action-link text-brand inline-flex items-center gap-1 text-sm"
        onClick={onBack}
      >
        <ArrowLeftIcon className="size-4" />
        Tất cả nhóm
      </button>
      <div className="mt-3 flex flex-wrap items-center justify-between gap-3">
        <h3
          id="student-group-heading"
          className="flex min-w-0 items-center gap-2 text-lg font-semibold"
        >
          <UsersIcon className="text-brand size-5 shrink-0" />
          <span className="wrap-break-word min-w-0">{name}</span>
          {group && (
            <span className="bg-brand-soft text-brand shrink-0 rounded-full px-2 py-0.5 text-xs font-semibold">
              {group.memberCount} học sinh
            </span>
          )}
        </h3>
        <button
          className="action-link text-brand text-sm"
          type="button"
          disabled={state.loading}
          onClick={state.refresh}
        >
          Làm mới
        </button>
      </div>
      {state.error && (
        <div
          role="alert"
          className="bg-danger-soft text-danger mt-3 flex flex-wrap items-center justify-between gap-3 rounded-md p-3"
        >
          <span className="wrap-break-word min-w-0">{state.error}</span>
          {!group && (
            <button className="action-link text-sm" type="button" onClick={state.refresh}>
              Thử lại
            </button>
          )}
        </div>
      )}
      {state.notice && (
        <p
          role="status"
          aria-live="polite"
          className="bg-success/10 text-success mt-3 rounded-md p-3 text-sm"
        >
          {state.notice}
        </p>
      )}
      {state.loading && !group ? (
        <p role="status" className="text-muted mt-4">
          Đang tải thành viên…
        </p>
      ) : group && !members.length ? (
        <div className="border-line mt-4 rounded-lg border border-dashed p-6 text-center">
          <UsersIcon className="text-brand mx-auto size-10" />
          <p className="mt-3 font-semibold">Nhóm chưa có học sinh</p>
          <p className="text-muted mt-1 text-sm">
            Nhóm trống vẫn được lưu; bài giao cho nhóm sẽ không có người nhận cho đến khi bạn thêm
            học sinh.
          </p>
        </div>
      ) : (
        group && (
          <MemberTable
            members={members}
            writable={writable}
            removingId={state.removingId}
            onRemove={setConfirm}
          />
        )
      )}
      {writable && group && <AddMembers state={state} />}
      <AnimatePresence>
        {confirm && (
          <ConfirmDialog
            title="Bỏ học sinh khỏi nhóm?"
            description={`${confirm.studentDisplayName || "Học sinh chưa cập nhật tên"} · ${identity(confirm)}. Học sinh vẫn ở trong lớp; lịch sử thành viên của nhóm được giữ lại.`}
            confirmLabel="Bỏ khỏi nhóm"
            warning
            busy={Boolean(state.removingId)}
            onCancel={() => setConfirm(null)}
            onConfirm={() =>
              void state.remove(confirm).then((success) => {
                if (success) setConfirm(null);
              })
            }
          />
        )}
      </AnimatePresence>
    </section>
  );
}

function MemberTable({
  members,
  writable,
  removingId,
  onRemove,
}: {
  members: StudentGroupMember[];
  writable: boolean;
  removingId: string;
  onRemove: (member: StudentGroupMember) => void;
}) {
  const headers = ["Tên", "Email / định danh", "Trạng thái", "Thêm lúc"];
  if (writable) headers.push("Thao tác");
  return (
    <div className="mt-4 overflow-x-auto" role="region" aria-label="Thành viên nhóm" tabIndex={0}>
      <table className="block w-full text-left text-sm sm:table">
        <thead className="text-muted border-line hidden border-b sm:table-header-group">
          <tr>
            {headers.map((label) => (
              <th key={label} scope="col" className="px-3 py-3 font-semibold">
                {label}
              </th>
            ))}
          </tr>
        </thead>
        <tbody className="block space-y-3 sm:table-row-group sm:space-y-0">
          {members.map((member) => {
            const inactive = member.enrollmentStatus !== "ACTIVE";
            return (
              <tr
                key={member.enrollmentId}
                className="border-line block rounded-lg border p-3 align-top sm:table-row sm:rounded-none sm:border-0 sm:border-b sm:p-0"
              >
                <th
                  scope="row"
                  className="wrap-break-word block text-base font-semibold sm:table-cell sm:min-w-36 sm:px-3 sm:py-4 sm:text-sm"
                >
                  {member.studentDisplayName || "Chưa cập nhật tên"}
                </th>
                <td data-label="Email / định danh" className={`${cell} wrap-break-word`}>
                  {identity(member)}
                </td>
                <td data-label="Trạng thái" className={cell}>
                  <span
                    className={`inline-block rounded-full px-2 py-0.5 text-xs font-semibold ${inactive ? "bg-danger-soft text-danger" : "bg-success/10 text-success"}`}
                  >
                    {member.enrollmentStatus === "ACTIVE"
                      ? "Đang học"
                      : member.enrollmentStatus === "REMOVED"
                        ? "Đã gỡ khỏi lớp"
                        : "Đã rời lớp"}
                  </span>
                  {inactive && (
                    <p className="text-muted mt-1 text-xs">Không nhận bài giao cho nhóm</p>
                  )}
                </td>
                <td data-label="Thêm lúc" className={`${cell} sm:min-w-40`}>
                  {date(member.addedAt)}
                </td>
                {writable && (
                  <td className="block pt-3 sm:table-cell sm:px-3 sm:py-4">
                    <button
                      type="button"
                      disabled={Boolean(removingId)}
                      onClick={() => onRemove(member)}
                      aria-label={`Bỏ ${member.studentDisplayName || "học sinh"} khỏi nhóm`}
                      className="border-danger/40 text-danger enabled:hover:bg-danger-soft inline-flex items-center gap-1 whitespace-nowrap rounded-md border px-3 py-2 font-semibold disabled:opacity-50"
                    >
                      <UserMinusIcon className="size-4" />
                      {removingId === member.enrollmentId ? "Đang bỏ…" : "Bỏ khỏi nhóm"}
                    </button>
                  </td>
                )}
              </tr>
            );
          })}
        </tbody>
      </table>
    </div>
  );
}

function AddMembers({ state }: { state: ReturnType<typeof useStudentGroupDetail> }) {
  const [query, setQuery] = useState("");
  const [selected, setSelected] = useState<Set<string>>(new Set());
  const visible = useMemo(() => {
    const needle = query.trim().toLocaleLowerCase("vi");
    if (!needle) return state.candidates;
    return state.candidates.filter((student) =>
      [student.studentDisplayName, student.studentMaskedEmail, student.studentEmail].some((value) =>
        value?.toLocaleLowerCase("vi").includes(needle),
      ),
    );
  }, [query, state.candidates]);
  const available = new Set(state.candidates.map((student) => student.id));
  const chosen = [...selected].filter((id) => available.has(id));
  const tooMany = chosen.length > MAX_ADD;
  function toggle(id: string) {
    setSelected((current) => {
      const next = new Set(current);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  }
  async function submit() {
    if (!chosen.length || tooMany || state.adding) return;
    if (await state.add(chosen)) setSelected(new Set());
  }
  return (
    <div className="border-line bg-paper mt-6 rounded-lg border p-4 shadow-[var(--surface-shadow)]">
      <h4 className="flex items-center gap-2 font-semibold">
        <PlusIcon className="text-brand size-4" />
        Thêm học sinh vào nhóm
      </h4>
      <p className="text-muted mt-1 text-sm">
        Chỉ hiện học sinh đang học trong lớp và chưa ở trong nhóm này.
      </p>
      {state.candidatesError && (
        <p role="alert" className="bg-danger-soft text-danger mt-3 rounded-md p-3 text-sm">
          {state.candidatesError}
        </p>
      )}
      {state.candidatesLoading && !state.candidates.length ? (
        <p role="status" className="text-muted mt-3 text-sm">
          Đang tải học sinh…
        </p>
      ) : !state.candidates.length && !state.hasMoreCandidates ? (
        !state.candidatesError && (
          <p className="text-muted mt-3 text-sm">Tất cả học sinh đang học đã ở trong nhóm.</p>
        )
      ) : (
        <>
          <label className="mt-3 block min-w-0 text-sm font-semibold" htmlFor="group-candidate">
            Tìm học sinh
            <input
              id="group-candidate"
              type="search"
              value={query}
              onChange={(event) => setQuery(event.target.value)}
              placeholder="Tên hoặc email đã che"
              autoComplete="off"
              className="border-line mt-2 w-full min-w-0 rounded-md border p-2 font-normal"
            />
          </label>
          <fieldset className="mt-3 min-w-0">
            <legend className="sr-only">Chọn học sinh</legend>
            {visible.length ? (
              <ul className="border-line divide-line max-h-72 divide-y overflow-y-auto rounded-md border">
                {visible.map((student) => (
                  <li key={student.id}>
                    <label className="hover:bg-app flex min-w-0 cursor-pointer items-start gap-3 p-3">
                      <input
                        type="checkbox"
                        className="accent-brand mt-1 size-4 shrink-0"
                        checked={selected.has(student.id)}
                        disabled={state.adding}
                        onChange={() => toggle(student.id)}
                      />
                      <span className="wrap-break-word min-w-0">
                        <span className="block font-semibold">
                          {student.studentDisplayName || "Chưa cập nhật tên"}
                        </span>
                        <span className="text-muted block text-sm">
                          {student.studentEmail ||
                            student.studentMaskedEmail ||
                            "Chưa có định danh"}
                        </span>
                      </span>
                    </label>
                  </li>
                ))}
              </ul>
            ) : (
              <p className="text-muted text-sm">Không có học sinh phù hợp.</p>
            )}
          </fieldset>
          {state.hasMoreCandidates && (
            <button
              type="button"
              className="action-link text-brand mt-3 text-sm"
              disabled={state.candidatesLoading}
              onClick={state.loadMoreCandidates}
            >
              {state.candidatesLoading ? "Đang tải…" : "Tải thêm học sinh"}
            </button>
          )}
          {tooMany && (
            <p role="alert" className="text-danger mt-3 text-sm">
              Mỗi lần chỉ thêm tối đa {MAX_ADD} học sinh.
            </p>
          )}
          <div className="mt-4 flex flex-wrap items-center gap-3">
            <button
              type="button"
              disabled={!chosen.length || tooMany || state.adding}
              onClick={() => void submit()}
              className="bg-brand enabled:hover:bg-brand/90 inline-flex items-center gap-2 rounded-md px-4 py-2 font-semibold text-white disabled:opacity-50"
            >
              <PlusIcon className="size-4" />
              {state.adding ? "Đang thêm…" : `Thêm ${chosen.length} học sinh`}
            </button>
            {chosen.length > 0 && !state.adding && (
              <button
                type="button"
                className="action-link text-muted text-sm"
                onClick={() => setSelected(new Set())}
              >
                Bỏ chọn
              </button>
            )}
          </div>
        </>
      )}
    </div>
  );
}

function identity(member: StudentGroupMember) {
  return member.studentEmail || member.studentMaskedEmail || "Chưa có định danh";
}
const cell =
  "mt-2 block before:block before:text-xs before:text-muted before:content-[attr(data-label)] sm:mt-0 sm:table-cell sm:px-3 sm:py-4 sm:before:content-none";
function date(value: string) {
  return new Date(value).toLocaleString("vi-VN", { timeZone: "Asia/Ho_Chi_Minh" });
}
