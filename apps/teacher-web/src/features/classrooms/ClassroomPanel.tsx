import { useRef, useState, type KeyboardEvent, type ReactNode } from "react";
import { motion } from "framer-motion";
import type { LoginSession } from "@teachmate/auth";
import { ActiveIndicator, Dialog, panelTransition } from "@teachmate/ui";
import type { Classroom } from "./api";
import { RosterImport } from "./RosterImport";
import { ControlsForm } from "./JoinControls";
import { RosterContent } from "./Roster";
import { ClassroomShare, EnrollmentCount } from "./ClassroomShare";
import { ClassroomCollaborators } from "./ClassroomCollaborators";
import { CollaboratorRoleBadge } from "./CollaboratorRoleBadge";
import { StudentGroups } from "./StudentGroups";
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
  // Workspace permission gates the action; the per-class role narrows it. Older responses
  // without the fields fall back to the workspace gate, and the server still enforces both.
  const canManageClass = canManage && (classroom.canManage ?? true);
  const canAdminister = canManage && (classroom.canManageCollaborators ?? true);
  const [tab, setTab] = useState<TabKey>("students");
  const tabs: Array<[TabKey, string]> = [
    ["students", "Học sinh"],
    ["groups", "Nhóm"],
    ["join", "Tham gia lớp"],
    ["collaborators", "Giáo viên"],
  ];
  if (canManageClass && classroom.status === "ACTIVE") tabs.push(["import", "Nhập danh sách"]);
  const selected = tabs.some(([value]) => value === tab) ? tab : "students";
  const buttons = useRef<Array<HTMLButtonElement | null>>([]);
  function navigate(event: KeyboardEvent<HTMLButtonElement>, index: number) {
    if (!["ArrowLeft", "ArrowRight", "Home", "End"].includes(event.key)) return;
    event.preventDefault();
    const next =
      event.key === "Home"
        ? 0
        : event.key === "End"
          ? tabs.length - 1
          : (index + (event.key === "ArrowRight" ? 1 : -1) + tabs.length) % tabs.length;
    setTab(tabs[next][0]);
    buttons.current[next]?.focus();
  }
  return (
    <Dialog title={classroom.name} panel onClose={onClose} busy={busy}>
      <div className="flex min-w-0 flex-wrap items-center gap-2">
        <p className="text-muted min-w-0 break-words">
          {classroom.subject} {classroom.gradeLevel}
        </p>
        <CollaboratorRoleBadge role={classroom.myRole} />
      </div>
      <p className="text-muted mt-2">
        {classroom.academicYear ? `Năm học ${classroom.academicYear}` : "Chưa gán năm học"}
      </p>
      <EnrollmentCount classroom={classroom} />
      {error && (
        <p role="alert" className="bg-danger-soft text-danger mt-3 rounded-md p-3">
          {error}
        </p>
      )}
      {(canManageClass || canAdminister) && (
        <div className="my-5 flex flex-wrap gap-3">
          {canManageClass && (
            <button
              className={actionButton}
              type="button"
              disabled={busy || classroom.status === "ARCHIVED"}
              onClick={onEdit}
            >
              Chỉnh sửa lớp
            </button>
          )}
          {canAdminister && (
            <button className={actionButton} type="button" disabled={busy} onClick={onClone}>
              Nhân bản lớp
            </button>
          )}
          {canAdminister && classroom.status === "ACTIVE" && (
            <button
              className="border-line text-danger enabled:hover:border-danger/40 enabled:hover:bg-danger-soft focus-visible:outline-danger cursor-pointer rounded-md border px-3 py-2 text-sm font-semibold focus-visible:outline-2 disabled:cursor-not-allowed disabled:opacity-50"
              type="button"
              disabled={busy}
              onClick={onArchive}
            >
              Lưu trữ lớp
            </button>
          )}
        </div>
      )}
      <div
        role="tablist"
        aria-label="Chi tiết lớp"
        className="border-line mt-5 flex flex-wrap gap-2 border-b pb-3"
      >
        {tabs.map(([value, label], index) => (
          <button
            key={value}
            ref={(node) => {
              buttons.current[index] = node;
            }}
            role="tab"
            id={`classroom-tab-${value}`}
            aria-controls={`classroom-panel-${value}`}
            aria-selected={selected === value}
            tabIndex={selected === value ? 0 : -1}
            onKeyDown={(event) => navigate(event, index)}
            type="button"
            onClick={() => setTab(value)}
            className={`focus-visible:outline-brand relative isolate cursor-pointer rounded-md px-4 py-2 font-semibold focus-visible:outline-2 ${selected === value ? "text-brand" : "text-muted hover:bg-app hover:text-ink"}`}
          >
            {selected === value && <ActiveIndicator layoutId={`classroom-${classroom.id}-tab`} />}
            {label}
          </button>
        ))}
      </div>
      <div
        role="tabpanel"
        id="classroom-panel-students"
        aria-labelledby="classroom-tab-students"
        hidden={selected !== "students"}
        className="pt-4"
      >
        {selected === "students" && (
          <TabContent>
            <RosterContent
              session={session}
              tenantId={tenantId}
              classroomId={classroom.id}
              summary={classroom}
              canManage={canManageClass}
              onChanged={onChanged}
            />
          </TabContent>
        )}
      </div>
      <div
        role="tabpanel"
        id="classroom-panel-groups"
        aria-labelledby="classroom-tab-groups"
        hidden={selected !== "groups"}
        className="pt-4"
      >
        {selected === "groups" && (
          <TabContent>
            <StudentGroups
              session={session}
              tenantId={tenantId}
              classroom={classroom}
              canManage={canManageClass}
            />
          </TabContent>
        )}
      </div>
      <div
        role="tabpanel"
        id="classroom-panel-join"
        aria-labelledby="classroom-tab-join"
        hidden={selected !== "join"}
        className="pt-4"
      >
        {selected === "join" && (
          <TabContent>
            <ClassroomShare classroom={classroom} />
            {canManageClass && classroom.status === "ACTIVE" ? (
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
          </TabContent>
        )}
      </div>
      <div
        role="tabpanel"
        id="classroom-panel-collaborators"
        aria-labelledby="classroom-tab-collaborators"
        hidden={selected !== "collaborators"}
        className="pt-4"
      >
        {selected === "collaborators" && (
          <TabContent>
            <ClassroomCollaborators
              session={session}
              tenantId={tenantId}
              classroom={classroom}
              canAdminister={canAdminister}
            />
          </TabContent>
        )}
      </div>
      {canManageClass && classroom.status === "ACTIVE" && (
        <div
          role="tabpanel"
          id="classroom-panel-import"
          aria-labelledby="classroom-tab-import"
          hidden={selected !== "import"}
          className="pt-4"
        >
          {selected === "import" && (
            <RosterImport
              session={session}
              tenantId={tenantId}
              classroomId={classroom.id}
              onChanged={onChanged}
            />
          )}
        </div>
      )}
    </Dialog>
  );
}
type TabKey = "groups" | "students" | "join" | "collaborators" | "import";
const actionButton =
  "border-line text-brand enabled:hover:border-brand enabled:hover:bg-brand-soft focus-visible:outline-brand cursor-pointer rounded-md border px-3 py-2 text-sm font-semibold focus-visible:outline-2 disabled:cursor-not-allowed disabled:opacity-50";
function TabContent({ children }: { children: ReactNode }) {
  return (
    <motion.div
      initial={{ opacity: 0, y: 6 }}
      animate={{ opacity: 1, y: 0 }}
      transition={panelTransition}
    >
      {children}
    </motion.div>
  );
}
