import { useEffect, useRef, useState } from "react";
import { NavLink, Outlet, useLocation } from "react-router-dom";
import {
  AccountAvatarButton,
  hasPermission,
  useActiveWorkspace,
  useAuthSession,
} from "@teachmate/auth/react";

const apiBaseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";

export function TeacherLayout() {
  const location = useLocation();
  const workspace = useActiveWorkspace();
  const session = useAuthSession()?.session;
  const [mobileNavigationOpen, setMobileNavigationOpen] = useState(false);
  const hasMultipleWorkspaces = (workspace?.availableWorkspaces.length ?? 0) > 1;
  const canReadMembers = Boolean(
    session &&
    workspace?.activeWorkspace?.workspaceType === "ORGANIZATION" &&
    hasPermission(session, "MEMBERSHIP_READ", workspace.activeWorkspace.workspaceId),
  );
  const canReadQuestions = Boolean(
    session &&
    workspace?.activeWorkspace &&
    hasPermission(session, "CONTENT_READ", workspace.activeWorkspace.workspaceId),
  );

  useEffect(() => setMobileNavigationOpen(false), [location.pathname]);

  useEffect(() => {
    if (!mobileNavigationOpen) return;
    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = "hidden";
    function closeOnEscape(event: KeyboardEvent) {
      if (event.key === "Escape") setMobileNavigationOpen(false);
    }
    document.addEventListener("keydown", closeOnEscape);
    return () => {
      document.body.style.overflow = previousOverflow;
      document.removeEventListener("keydown", closeOnEscape);
    };
  }, [mobileNavigationOpen]);

  return (
    <div className="bg-app text-ink grid min-h-screen md:grid-cols-[240px_1fr]">
      <aside className="border-line bg-paper sticky top-0 hidden h-screen min-w-0 flex-col self-start overflow-hidden border-r px-5 py-7 md:flex">
        <TeacherNavigation canReadMembers={canReadMembers} canReadQuestions={canReadQuestions} />
      </aside>
      <div className="min-w-0">
        <header className="border-line bg-paper/90 sticky top-0 z-40 flex h-16 items-center gap-2 border-b px-3 backdrop-blur-xl sm:h-20 sm:gap-3 sm:px-5 md:px-10">
          <button
            aria-controls="teacher-mobile-navigation"
            aria-expanded={mobileNavigationOpen}
            aria-label="Mở menu điều hướng"
            className="border-line grid size-10 shrink-0 cursor-pointer place-items-center rounded-xl border md:hidden"
            onClick={() => setMobileNavigationOpen(true)}
            type="button"
          >
            <MenuIcon />
          </button>
          <a
            className="font-display text-ink hidden items-center gap-2 text-lg font-semibold no-underline sm:flex md:hidden"
            href="/"
          >
            <span className="twin-signal" aria-hidden="true" /> ExamTwin
            <small className="sr-only">Educator</small>
          </a>
          <div className="ml-auto flex min-w-0 items-center gap-2 sm:gap-3">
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
        <main className="min-w-0 p-4 sm:p-6 md:p-10 lg:p-16">
          <Outlet key={workspace?.activeWorkspace?.workspaceId ?? "no-workspace"} />
        </main>
      </div>
      {mobileNavigationOpen && (
        <div className="fixed inset-0 z-50 md:hidden">
          <button
            aria-label="Đóng menu điều hướng"
            className="absolute inset-0 cursor-default bg-slate-950/40 backdrop-blur-[2px]"
            onClick={() => setMobileNavigationOpen(false)}
            type="button"
          />
          <aside
            aria-label="Điều hướng giáo viên"
            className="border-line bg-paper relative flex h-full w-[min(84vw,320px)] flex-col overflow-hidden border-r px-5 py-6 shadow-2xl"
            id="teacher-mobile-navigation"
          >
            <button
              aria-label="Đóng menu"
              className="border-line absolute right-4 top-5 grid size-10 cursor-pointer place-items-center rounded-xl border"
              onClick={() => setMobileNavigationOpen(false)}
              type="button"
            >
              <CloseIcon />
            </button>
            <TeacherNavigation
              canReadMembers={canReadMembers}
              canReadQuestions={canReadQuestions}
            />
          </aside>
        </div>
      )}
    </div>
  );
}

function TeacherNavigation({
  canReadMembers,
  canReadQuestions,
}: {
  canReadMembers: boolean;
  canReadQuestions: boolean;
}) {
  const links = [
    { label: "Tổng quan", to: "/", end: true },
    { label: "Lớp học", to: "/classrooms" },
    { label: "Chẩn đoán", to: "/diagnostics" },
    { label: "Tổ chức", to: "/organization" },
    ...(canReadMembers ? [{ label: "Thành viên", to: "/members" }] : []),
    ...(canReadQuestions ? [{ label: "Ngân hàng câu hỏi", to: "/questions" }] : []),
  ];
  return (
    <>
      <a
        className="font-display text-ink flex min-w-0 items-center gap-3 pr-12 text-xl font-semibold no-underline md:pr-0"
        href="/"
      >
        <span className="twin-signal" aria-hidden="true" /> ExamTwin
        <small className="sr-only">Educator</small>
      </a>
      <nav className="mt-10 grid min-h-0 flex-1 content-start gap-2 overflow-y-auto">
        {links.map((link) => (
          <NavLink
            className={({ isActive }) =>
              `rounded-lg px-4 py-3 text-[15px] font-medium no-underline transition-colors ${isActive ? "bg-brand-soft text-brand" : "text-muted hover:bg-app hover:text-ink"}`
            }
            end={link.end}
            key={link.to}
            to={link.to}
          >
            {link.label}
          </NavLink>
        ))}
        {["Bài đánh giá", "Báo cáo"].map((item) => (
          <span className="text-muted rounded-lg px-4 py-3 text-[15px]" key={item}>
            {item}
          </span>
        ))}
      </nav>
      <button
        className="border-line bg-paper text-muted hover:bg-app hover:text-ink mt-5 cursor-pointer rounded-lg border px-4 py-3 text-left text-[15px] font-semibold transition-colors"
        onClick={logoutCompletely}
        type="button"
      >
        Đăng xuất
      </button>
    </>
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
        className="border-line bg-paper text-ink focus:border-brand flex w-36 cursor-pointer items-center justify-between gap-2 rounded-xl border px-3 py-2.5 text-left text-sm font-semibold shadow-sm outline-none sm:w-60 sm:gap-3 sm:px-4 sm:py-3 sm:text-[15px] lg:w-72"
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
          className="border-line bg-paper absolute right-0 top-full z-50 mt-2 w-[min(18rem,calc(100vw-1.5rem))] overflow-hidden rounded-xl border p-1.5 shadow-xl"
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

function MenuIcon() {
  return (
    <svg aria-hidden="true" className="size-5" fill="none" viewBox="0 0 24 24">
      <path
        d="M4 7h16M4 12h16M4 17h16"
        stroke="currentColor"
        strokeLinecap="round"
        strokeWidth="2"
      />
    </svg>
  );
}

function CloseIcon() {
  return (
    <svg aria-hidden="true" className="size-5" fill="none" viewBox="0 0 24 24">
      <path d="m6 6 12 12M18 6 6 18" stroke="currentColor" strokeLinecap="round" strokeWidth="2" />
    </svg>
  );
}

function logoutCompletely() {
  const authUrl = import.meta.env.VITE_AUTH_WEB_URL ?? "http://localhost:5176";
  window.location.assign(`${authUrl}/logout`);
}
