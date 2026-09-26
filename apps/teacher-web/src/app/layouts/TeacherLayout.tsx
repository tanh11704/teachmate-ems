import { useEffect, useRef, useState } from "react";
import { NavLink, Outlet } from "react-router-dom";
import {
  AccountAvatarButton,
  hasPermission,
  useActiveWorkspace,
  useAuthSession,
} from "@teachmate/auth/react";

const apiBaseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";

export function TeacherLayout() {
  const workspace = useActiveWorkspace();
  const session = useAuthSession()?.session;
  const hasMultipleWorkspaces = (workspace?.availableWorkspaces.length ?? 0) > 1;
  const canReadMembers = Boolean(
    session &&
    workspace?.activeWorkspace?.workspaceType === "ORGANIZATION" &&
    hasPermission(session, "MEMBERSHIP_READ", workspace.activeWorkspace.workspaceId),
  );
  return (
    <div className="bg-app text-ink grid min-h-screen md:grid-cols-[240px_1fr]">
      <aside className="border-line bg-paper sticky top-0 hidden h-screen min-w-0 flex-col self-start overflow-hidden border-r px-5 py-7 md:flex">
        <a
          className="font-display text-ink flex min-w-0 items-center gap-3 text-xl font-semibold no-underline"
          href="/"
        >
          <span className="twin-signal" aria-hidden="true" /> ExamTwin
          <small className="sr-only">Educator</small>
        </a>
        <nav className="mt-10 grid min-h-0 flex-1 content-start gap-2 overflow-y-auto">
          <NavLink
            className={({ isActive }) =>
              `rounded-md px-3 py-2.5 text-sm font-medium no-underline transition-colors ${isActive ? "bg-brand-soft text-brand" : "text-muted hover:bg-app hover:text-ink"}`
            }
            end
            to="/"
          >
            Tổng quan
          </NavLink>
          <NavLink
            className={({ isActive }) =>
              `rounded-md px-3 py-2.5 text-sm font-medium no-underline transition-colors ${isActive ? "bg-brand-soft text-brand" : "text-muted hover:bg-app hover:text-ink"}`
            }
            to="/classrooms"
          >
            Lớp học
          </NavLink>
          <NavLink
            className={({ isActive }) =>
              `rounded-md px-3 py-2.5 text-sm font-medium no-underline transition-colors ${isActive ? "bg-brand-soft text-brand" : "text-muted hover:bg-app hover:text-ink"}`
            }
            to="/organization"
          >
            Tổ chức
          </NavLink>
          {canReadMembers && (
            <NavLink
              className={({ isActive }) =>
                `rounded-md px-3 py-2.5 text-sm font-medium no-underline transition-colors ${isActive ? "bg-brand-soft text-brand" : "text-muted hover:bg-app hover:text-ink"}`
              }
              to="/members"
            >
              Thành viên
            </NavLink>
          )}
          {["Ngân hàng câu hỏi", "Bài đánh giá", "Báo cáo"].map((item) => (
            <span className="text-muted rounded-md px-3 py-2.5 text-sm" key={item}>
              {item}
            </span>
          ))}
        </nav>
        <button
          className="border-line bg-paper text-muted hover:bg-app hover:text-ink mt-auto cursor-pointer rounded-md border px-3 py-2.5 text-left text-sm font-semibold transition-colors"
          type="button"
          onClick={logoutCompletely}
        >
          Đăng xuất
        </button>
      </aside>
      <div className="min-w-0">
        <header className="border-line bg-paper/90 sticky top-0 z-40 flex h-20 items-center gap-3 border-b px-5 backdrop-blur-xl md:px-10">
          <a
            className="font-display text-ink flex items-center gap-2 text-lg font-semibold no-underline md:hidden"
            href="/"
          >
            <span className="twin-signal" aria-hidden="true" /> ExamTwin
            <small className="sr-only">Educator</small>
          </a>
          <div className="ml-auto flex min-w-0 items-center gap-3">
            {hasMultipleWorkspaces ? (
              <WorkspaceSwitcher />
            ) : (
              workspace?.activeWorkspace && (
                <span className="text-muted max-w-48 truncate text-sm font-semibold">
                  {workspace.activeWorkspace.workspaceName}
                </span>
              )
            )}
            <AccountAvatarButton baseUrl={apiBaseUrl} />
          </div>
        </header>
        <main className="p-5 md:p-12 lg:p-16">
          <Outlet key={workspace?.activeWorkspace?.workspaceId ?? "no-workspace"} />
        </main>
      </div>
    </div>
  );
}

function WorkspaceSwitcher() {
  const workspace = useActiveWorkspace();
  const [open, setOpen] = useState(false);
  const root = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!open) return;
    function closeOnOutsideClick(event: PointerEvent) {
      if (!root.current?.contains(event.target as Node)) setOpen(false);
    }
    function closeOnEscape(event: KeyboardEvent) {
      if (event.key === "Escape") setOpen(false);
    }
    document.addEventListener("pointerdown", closeOnOutsideClick);
    document.addEventListener("keydown", closeOnEscape);
    return () => {
      document.removeEventListener("pointerdown", closeOnOutsideClick);
      document.removeEventListener("keydown", closeOnEscape);
    };
  }, [open]);

  if (!workspace?.activeWorkspace) return null;

  return (
    <div className="relative" ref={root}>
      <button
        aria-expanded={open}
        aria-haspopup="listbox"
        aria-label="Chọn không gian làm việc"
        className="border-line bg-paper text-ink focus:border-brand flex w-44 cursor-pointer items-center justify-between gap-3 rounded-xl border px-4 py-3 text-left text-[15px] font-semibold shadow-sm outline-none sm:w-60 lg:w-72"
        onClick={() => setOpen((current) => !current)}
        type="button"
      >
        <span className="truncate">{workspace.activeWorkspace.workspaceName}</span>
        <svg
          aria-hidden="true"
          className={`size-4 shrink-0 transition ${open ? "rotate-180" : ""}`}
          fill="none"
          viewBox="0 0 24 24"
        >
          <path
            d="m6 9 6 6 6-6"
            stroke="currentColor"
            strokeLinecap="round"
            strokeLinejoin="round"
            strokeWidth="2"
          />
        </svg>
      </button>
      {open && (
        <div
          aria-label="Các không gian làm việc"
          className="border-line bg-paper absolute right-0 top-full z-50 mt-2 w-72 overflow-hidden rounded-xl border p-1.5 shadow-xl"
          role="listbox"
        >
          {workspace.availableWorkspaces.map((item) => {
            const selected = item.workspaceId === workspace.activeWorkspace?.workspaceId;
            return (
              <button
                aria-selected={selected}
                className={`min-h-13 flex w-full cursor-pointer items-center gap-3 rounded-lg px-4 py-3 text-left text-[15px] font-semibold transition ${selected ? "bg-brand-soft text-brand" : "text-ink hover:bg-app"}`}
                key={item.workspaceId}
                onClick={() => {
                  workspace.selectWorkspace(item.workspaceId);
                  setOpen(false);
                }}
                role="option"
                type="button"
              >
                <span
                  aria-hidden="true"
                  className={`grid size-5 shrink-0 place-items-center rounded-full border ${selected ? "border-brand bg-brand text-white" : "border-line"}`}
                >
                  {selected && (
                    <svg className="size-3" fill="none" viewBox="0 0 12 12">
                      <path
                        d="m2.5 6 2.2 2.2L9.5 3.8"
                        stroke="currentColor"
                        strokeLinecap="round"
                        strokeLinejoin="round"
                        strokeWidth="1.8"
                      />
                    </svg>
                  )}
                </span>
                <span className="truncate">{item.workspaceName}</span>
              </button>
            );
          })}
        </div>
      )}
    </div>
  );
}

function logoutCompletely() {
  const authUrl = import.meta.env.VITE_AUTH_WEB_URL ?? "http://localhost:5176";
  window.location.assign(`${authUrl}/logout`);
}
