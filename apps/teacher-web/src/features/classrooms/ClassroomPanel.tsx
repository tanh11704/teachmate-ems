import { useRef, useState, type KeyboardEvent } from "react";
import type { LoginSession } from "@teachmate/auth";
import { Dialog } from "@teachmate/ui";
import type { Classroom } from "./api";
import { ControlsForm } from "./JoinControls";
import { RosterContent } from "./Roster";
import { ClassroomShare, EnrollmentCount } from "./ClassroomShare";
export function ClassroomPanel({
  classroom,
  session,
  tenantId,
  canManage,
  busy,
  error,
  onClose,
  onEdit,
  onClone,
  onArchive,
  onChanged,
}: {
  classroom: Classroom;
  session: LoginSession;
  tenantId: string;
  canManage: boolean;
  busy: boolean;
  error: string;
  onClose: () => void;
  onEdit: () => void;
  onClone: () => void;
  onArchive: () => void;
  onChanged: () => void;
}) {
  const [tab, setTab] = useState<"students" | "join">("students");
  const buttons = useRef<Array<HTMLButtonElement | null>>([]);
  function navigate(event: KeyboardEvent<HTMLButtonElement>, index: number) {
    if (!["ArrowLeft", "ArrowRight", "Home", "End"].includes(event.key)) return;
    event.preventDefault();
    const next = event.key === "Home" ? 0 : event.key === "End" ? 1 : 1 - index;
    setTab(next === 0 ? "students" : "join");
    buttons.current[next]?.focus();
  }
  return (
    <Dialog title={classroom.name} panel onClose={onClose} busy={busy}>
      <p className="text-muted">
        {classroom.subject} {classroom.gradeLevel}
      </p>
      <EnrollmentCount classroom={classroom} />
      {error && (
        <p role="alert" className="bg-danger-soft text-danger mt-3 rounded-md p-3">
          {error}
        </p>
      )}
      {canManage && (
        <div className="my-5 flex flex-wrap gap-3">
          <button
            className="text-brand"
            type="button"
            disabled={busy || classroom.status === "ARCHIVED"}
            onClick={onEdit}
          >
            Chỉnh sửa lớp
          </button>
          <button className="text-brand" type="button" disabled={busy} onClick={onClone}>
            Nhân bản lớp
          </button>
          {classroom.status === "ACTIVE" && (
            <button className="text-danger" type="button" disabled={busy} onClick={onArchive}>
              Lưu trữ lớp
            </button>
          )}
        </div>
      )}
      <div
        role="tablist"
        aria-label="Chi tiết lớp"
        className="border-line mt-5 flex gap-2 border-b pb-3"
      >
        {(
          [
            ["students", "Học sinh"],
            ["join", "Tham gia lớp"],
          ] as const
        ).map(([value, label], index) => (
          <button
            key={value}
            ref={(node) => {
              buttons.current[index] = node;
            }}
            role="tab"
            id={`classroom-tab-${value}`}
            aria-controls={`classroom-panel-${value}`}
            aria-selected={tab === value}
            tabIndex={tab === value ? 0 : -1}
            onKeyDown={(event) => navigate(event, index)}
            type="button"
            onClick={() => setTab(value)}
            className={`rounded-md px-4 py-2 font-semibold ${tab === value ? "bg-brand-soft text-brand" : "text-muted"}`}
          >
            {label}
          </button>
        ))}
      </div>
      <div
        role="tabpanel"
        id="classroom-panel-students"
        aria-labelledby="classroom-tab-students"
        hidden={tab !== "students"}
        className="pt-4"
      >
        {tab === "students" && (
          <RosterContent
            session={session}
            tenantId={tenantId}
            classroomId={classroom.id}
            summary={classroom}
            onChanged={onChanged}
          />
        )}
      </div>
      <div
        role="tabpanel"
        id="classroom-panel-join"
        aria-labelledby="classroom-tab-join"
        hidden={tab !== "join"}
        className="pt-4"
      >
        {tab === "join" && (
          <>
            <ClassroomShare classroom={classroom} />
            {canManage && classroom.status === "ACTIVE" ? (
              <ControlsForm
                session={session}
                tenantId={tenantId}
                classroomId={classroom.id}
                onCodeChange={() => onChanged()}
                onSettingsChange={onChanged}
              />
            ) : (
              <p className="text-muted mt-4">
                {classroom.status === "ARCHIVED"
                  ? "Lớp đã lưu trữ không nhận học sinh."
                  : "Bạn chỉ có quyền xem điều kiện tham gia."}
              </p>
            )}
          </>
        )}
      </div>
    </Dialog>
  );
}
