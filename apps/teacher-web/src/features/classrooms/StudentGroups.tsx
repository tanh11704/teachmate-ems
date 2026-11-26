import { useRef, useState, type FormEvent, type KeyboardEvent } from "react";
import type { LoginSession } from "@teachmate/auth";
import type { Classroom, StudentGroupSummary } from "./api";
import { GROUP_NAME_MAX, normalizeGroupName, useStudentGroups } from "./useStudentGroups";
import { StudentGroupDetail } from "./StudentGroupDetail";
import { PencilIcon, PlusIcon, UsersIcon } from "./groupIcons";

type Props = {
  session: LoginSession;
  tenantId: string;
  classroom: Classroom;
  canManage: boolean;
};

export function StudentGroups({ session, tenantId, classroom, canManage }: Props) {
  const state = useStudentGroups(session, tenantId, classroom.id);
  const [openId, setOpenId] = useState<string | null>(null);
  const writable = canManage && classroom.status === "ACTIVE";
  const opener = useRef<Record<string, HTMLButtonElement | null>>({});
  const open = openId ? state.groups.find((group) => group.id === openId) : undefined;

  if (openId) {
    return (
      <StudentGroupDetail
        session={session}
        tenantId={tenantId}
        classroomId={classroom.id}
        groupId={openId}
        fallbackName={open?.name}
        writable={writable}
        onChanged={state.refresh}
        onBack={() => {
          const id = openId;
          setOpenId(null);
          requestAnimationFrame(() => opener.current[id]?.focus());
        }}
      />
    );
  }

  return (
    <section aria-labelledby="student-groups-heading">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h3
          id="student-groups-heading"
          className="flex min-w-0 items-center gap-2 text-lg font-semibold"
        >
          <UsersIcon className="text-brand size-5 shrink-0" />
          <span>Nhóm học sinh</span>
          {!state.loading && !state.error && (
            <span className="bg-brand-soft text-brand rounded-full px-2 py-0.5 text-xs font-semibold">
              {state.groups.length}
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
      <p className="text-muted mt-2 text-sm">
        Chia học sinh đang học thành các nhóm để giao bài riêng. Một học sinh có thể thuộc nhiều
        nhóm.
      </p>
      {classroom.status === "ARCHIVED" ? (
        <p className="text-muted mt-3 text-sm">Lớp đã lưu trữ — nhóm chỉ để xem.</p>
      ) : (
        !canManage && <p className="text-muted mt-3 text-sm">Bạn chỉ có quyền xem nhóm.</p>
      )}
      {writable && <CreateGroupForm creating={state.creating} create={state.create} />}
      {state.error ? (
        <div
          role="alert"
          className="bg-danger-soft text-danger mt-4 flex flex-wrap items-center justify-between gap-3 rounded-md p-3"
        >
          <span className="wrap-break-word min-w-0">{state.error}</span>
          <button className="action-link text-sm" type="button" onClick={state.refresh}>
            Thử lại
          </button>
        </div>
      ) : state.loading ? (
        <p role="status" className="text-muted mt-4">
          Đang tải nhóm…
        </p>
      ) : !state.groups.length ? (
        <div className="border-line mt-4 rounded-lg border border-dashed p-6 text-center">
          <UsersIcon className="text-brand mx-auto size-10" />
          <p className="mt-3 font-semibold">Lớp chưa có nhóm nào</p>
          <p className="text-muted mt-1 text-sm">
            Tạo nhóm để chia học sinh và giao bài riêng cho từng nhóm.
          </p>
        </div>
      ) : (
        <ul className="mt-4 grid gap-3 sm:grid-cols-2" aria-label="Danh sách nhóm">
          {state.groups.map((group) => (
            <GroupCard
              key={group.id}
              group={group}
              writable={writable}
              renaming={state.renamingId === group.id}
              rename={(name) => state.rename(group.id, name)}
              openerRef={(node) => {
                opener.current[group.id] = node;
              }}
              onOpen={() => setOpenId(group.id)}
            />
          ))}
        </ul>
      )}
    </section>
  );
}

function CreateGroupForm({
  creating,
  create,
}: {
  creating: boolean;
  create: ReturnType<typeof useStudentGroups>["create"];
}) {
  const [name, setName] = useState("");
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (creating) return;
    setNotice("");
    const result = await create(name);
    if (result.ok) {
      setName("");
      setError("");
      setNotice(`Đã tạo nhóm “${result.group.name}”.`);
    } else setError(result.error);
  }
  return (
    <form
      className="border-line bg-paper mt-4 grid gap-3 rounded-lg border p-4 shadow-[var(--surface-shadow)] sm:grid-cols-[minmax(0,1fr)_auto] sm:items-end"
      onSubmit={(event) => void submit(event)}
      noValidate
    >
      <label className="block min-w-0 font-semibold" htmlFor="group-name">
        Tên nhóm
        <input
          id="group-name"
          name="name"
          value={name}
          maxLength={GROUP_NAME_MAX}
          placeholder="Ví dụ: Nhóm ôn tập 1"
          autoComplete="off"
          aria-invalid={Boolean(error)}
          aria-describedby={error ? "group-name-error" : undefined}
          onChange={(event) => {
            setName(event.target.value);
            if (error) setError("");
          }}
          className="border-line aria-invalid:border-danger mt-2 w-full min-w-0 rounded-md border p-3 font-normal"
          disabled={creating}
        />
      </label>
      <button
        type="submit"
        disabled={creating}
        className="bg-brand enabled:hover:bg-brand/90 inline-flex items-center justify-center gap-2 whitespace-nowrap rounded-md px-4 py-3 font-semibold text-white disabled:opacity-50"
      >
        <PlusIcon className="size-4" />
        {creating ? "Đang tạo…" : "Tạo nhóm"}
      </button>
      {error && (
        <p id="group-name-error" role="alert" className="text-danger text-sm sm:col-span-2">
          {error}
        </p>
      )}
      {notice && (
        <p role="status" aria-live="polite" className="text-success text-sm sm:col-span-2">
          {notice}
        </p>
      )}
    </form>
  );
}

function GroupCard({
  group,
  writable,
  renaming,
  rename,
  openerRef,
  onOpen,
}: {
  group: StudentGroupSummary;
  writable: boolean;
  renaming: boolean;
  rename: (name: string) => ReturnType<ReturnType<typeof useStudentGroups>["rename"]>;
  openerRef: (node: HTMLButtonElement | null) => void;
  onOpen: () => void;
}) {
  const [editing, setEditing] = useState(false);
  const [value, setValue] = useState(group.name);
  const [error, setError] = useState("");
  const trigger = useRef<HTMLButtonElement>(null);
  const inputId = `group-rename-${group.id}`;
  function close() {
    setEditing(false);
    setError("");
    requestAnimationFrame(() => trigger.current?.focus());
  }
  async function save() {
    if (renaming) return;
    const { name, error: invalid } = normalizeGroupName(value);
    if (invalid) return setError(invalid);
    if (name === group.name) return close();
    const result = await rename(value);
    if (result.ok) close();
    else setError(result.error);
  }
  function keys(event: KeyboardEvent<HTMLInputElement>) {
    if (event.key === "Enter") {
      event.preventDefault();
      void save();
    } else if (event.key === "Escape") {
      event.preventDefault();
      event.stopPropagation();
      close();
    }
  }
  return (
    <li className="border-line bg-paper flex min-w-0 flex-col gap-3 rounded-lg border p-4 shadow-[var(--surface-shadow)]">
      {editing ? (
        <div className="min-w-0">
          <label className="text-sm font-semibold" htmlFor={inputId}>
            Tên mới cho nhóm
          </label>
          <input
            id={inputId}
            autoFocus
            value={value}
            maxLength={GROUP_NAME_MAX}
            disabled={renaming}
            aria-invalid={Boolean(error)}
            aria-describedby={error ? `${inputId}-error` : undefined}
            onChange={(event) => {
              setValue(event.target.value);
              if (error) setError("");
            }}
            onKeyDown={keys}
            className="border-line aria-invalid:border-danger mt-2 w-full min-w-0 rounded-md border p-2"
          />
          {error && (
            <p id={`${inputId}-error`} role="alert" className="text-danger mt-2 text-sm">
              {error}
            </p>
          )}
          <div className="mt-3 flex flex-wrap gap-2">
            <button
              type="button"
              disabled={renaming}
              onClick={() => void save()}
              className="bg-brand enabled:hover:bg-brand/90 rounded-md px-3 py-2 text-sm font-semibold text-white disabled:opacity-50"
            >
              {renaming ? "Đang lưu…" : "Lưu"}
            </button>
            <button
              type="button"
              disabled={renaming}
              onClick={close}
              className="border-line enabled:hover:bg-app rounded-md border px-3 py-2 text-sm font-semibold disabled:opacity-50"
            >
              Hủy
            </button>
          </div>
        </div>
      ) : (
        <div className="flex min-w-0 flex-wrap items-start justify-between gap-2">
          <p className="wrap-break-word min-w-0 flex-1 font-semibold">{group.name}</p>
          <span
            className={`shrink-0 rounded-full px-2 py-0.5 text-xs font-semibold ${group.memberCount ? "bg-brand-soft text-brand" : "bg-app text-muted"}`}
          >
            {group.memberCount} học sinh
          </span>
        </div>
      )}
      {!editing && (
        <div className="mt-auto flex flex-wrap items-center gap-x-4 gap-y-2 text-sm">
          <button
            ref={openerRef}
            type="button"
            className="action-link text-brand"
            onClick={onOpen}
            aria-label={`Xem thành viên nhóm ${group.name}`}
          >
            Xem thành viên
          </button>
          {writable && (
            <button
              ref={trigger}
              type="button"
              className="action-link text-muted hover:text-ink inline-flex items-center gap-1"
              aria-label={`Đổi tên nhóm ${group.name}`}
              onClick={() => {
                setValue(group.name);
                setEditing(true);
              }}
            >
              <PencilIcon className="size-4" />
              Đổi tên
            </button>
          )}
        </div>
      )}
    </li>
  );
}
