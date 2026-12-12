import { useEffect, useRef, useState } from "react";
import { AnimatePresence, LayoutGroup, motion } from "framer-motion";
import { NavLink, Outlet, useLocation } from "react-router-dom";
import { ActiveIndicator, panelTransition, snappySpring } from "@teachmate/ui";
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
  const canReadSubscription = Boolean(
    session &&
    workspace?.activeWorkspace &&
    hasPermission(session, "SUBSCRIPTION_READ", workspace.activeWorkspace.workspaceId),
  );
  const canReadQuestions = Boolean(
    session &&
    workspace?.activeWorkspace &&
    hasPermission(session, "CONTENT_READ", workspace.activeWorkspace.workspaceId),
  );
  const canBrowsePacks = Boolean(workspace?.activeWorkspace?.roles?.includes("TEACHER"));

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
        <LayoutGroup id="teacher-desktop-navigation">
          <TeacherNavigation
            canBrowsePacks={canBrowsePacks}
            canReadMembers={canReadMembers}
            canReadQuestions={canReadQuestions}
            canReadSubscription={canReadSubscription}
          />
        </LayoutGroup>
      </aside>
      <div className="min-w-0">
        <header className="border-line bg-paper/90 sticky top-0 z-40 flex h-16 items-center gap-2 border-b px-3 backdrop-blur-xl sm:h-20 sm:gap-3 sm:px-5 md:px-10">
          <button
            aria-controls="teacher-mobile-navigation"
            aria-expanded={mobileNavigationOpen}
            aria-label="Mở menu điều hướng"
            className="border-line text-muted hover:bg-app hover:text-ink grid size-10 shrink-0 cursor-pointer place-items-center rounded-xl border md:hidden"
            onClick={() => setMobileNavigationOpen(true)}
            type="button"
          >
            <MenuIcon />
          </button>
          <a
            className="font-display text-ink hidden items-center gap-2 rounded-lg text-lg font-semibold no-underline hover:opacity-80 sm:flex md:hidden"
            href="/"
          >
            <span className="twin-signal" aria-hidden="true" /> TeachMate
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
            <NavLink
              to="/moderation-decisions"
              className="text-brand focus-visible:ring-brand/30 hover:bg-brand-soft flex min-w-0 cursor-pointer items-center rounded-lg px-2 py-2 text-center text-xs font-semibold focus-visible:ring-4 sm:text-sm"
            >
              Kiểm duyệt của tôi
            </NavLink>
          </div>
        </header>
        <main className="min-w-0 p-4 sm:p-6 md:p-10 lg:p-16">
          <Outlet key={workspace?.activeWorkspace?.workspaceId ?? "no-workspace"} />
        </main>
      </div>
      <AnimatePresence>
        {mobileNavigationOpen && (
          <div className="fixed inset-0 z-50 md:hidden">
            <motion.button
              animate={{ opacity: 1 }}
              aria-label="Đóng menu điều hướng"
              className="absolute inset-0 cursor-default bg-slate-950/40 backdrop-blur-[2px] active:transform-none"
              exit={{ opacity: 0 }}
              initial={{ opacity: 0 }}
              onClick={() => setMobileNavigationOpen(false)}
              transition={panelTransition}
              type="button"
            />
            <motion.aside
              animate={{ x: 0 }}
              aria-label="Điều hướng giáo viên"
              className="border-line bg-paper relative flex h-full w-[min(84vw,320px)] flex-col overflow-hidden border-r px-5 py-6 shadow-2xl"
              exit={{ x: "-100%" }}
              id="teacher-mobile-navigation"
              initial={{ x: "-100%" }}
              transition={panelTransition}
            >
              <button
                aria-label="Đóng menu"
                className="border-line text-muted hover:bg-app hover:text-ink absolute right-4 top-5 grid size-10 cursor-pointer place-items-center rounded-xl border"
                onClick={() => setMobileNavigationOpen(false)}
                type="button"
              >
                <CloseIcon />
              </button>
              <LayoutGroup id="teacher-mobile-navigation">
                <TeacherNavigation
                  canBrowsePacks={canBrowsePacks}
                  canReadMembers={canReadMembers}
                  canReadQuestions={canReadQuestions}
                  canReadSubscription={canReadSubscription}
                />
              </LayoutGroup>
            </motion.aside>
          </div>
        )}
      </AnimatePresence>
    </div>
  );
}

function TeacherNavigation({
  canBrowsePacks,
  canReadMembers,
  canReadQuestions,
  canReadSubscription,
}: {
  canBrowsePacks: boolean;
  canReadMembers: boolean;
  canReadQuestions: boolean;
  canReadSubscription: boolean;
}) {
  const links = [
    { label: "Tổng quan", to: "/", end: true },
    { label: "Tùy chọn thông báo", to: "/notification-preferences" },
    { label: "Lớp học", to: "/classrooms" },
    { label: "Bài đánh giá", to: "/assessments" },
    { label: "Tổ chức", to: "/organization" },
    ...(canReadMembers ? [{ label: "Thành viên", to: "/members" }] : []),
    ...(canReadQuestions ? [{ label: "Chương trình học", to: "/curriculum" }] : []),
    ...(canReadQuestions ? [{ label: "Ngân hàng câu hỏi", to: "/questions" }] : []),
    ...(canBrowsePacks ? [{ label: "Kho gói câu hỏi", to: "/question-packs" }] : []),
    ...(canReadSubscription ? [{ label: "Gói & hạn mức", to: "/usage" }] : []),
  ];
  return (
    <>
      <a
        className="font-display text-ink flex min-w-0 items-center gap-3 rounded-lg pr-12 text-xl font-semibold no-underline hover:opacity-80 md:pr-0"
        href="/"
      >
        <span className="twin-signal" aria-hidden="true" /> TeachMate
        <small className="sr-only">Educator</small>
      </a>
      <nav className="mt-10 grid min-h-0 flex-1 content-start gap-2 overflow-y-auto">
        {links.map((link) => (
          <NavLink
            className={({ isActive }) =>
              `focus-visible:ring-brand relative isolate cursor-pointer rounded-lg px-4 py-3 text-[15px] font-medium no-underline focus-visible:ring-2 active:scale-[0.98] ${isActive ? "text-brand font-semibold" : "text-muted hover:bg-app hover:text-ink"}`
            }
            end={link.end}
            key={link.to}
            to={link.to}
          >
            {({ isActive }) => (
              <>
                {isActive && <ActiveIndicator layoutId="teacher-navigation-active" />}
                {isActive && (
                  <motion.span
                    aria-hidden="true"
                    className="bg-brand absolute inset-y-2 left-0 w-1 rounded-full"
                    layoutId="teacher-navigation-accent"
                    transition={snappySpring}
                  />
                )}
                {link.label}
              </>
            )}
          </NavLink>
        ))}
        {["Báo cáo"].map((item) => (
          <span
            aria-disabled="true"
            className="text-muted/60 flex cursor-not-allowed items-center justify-between gap-2 rounded-lg px-4 py-3 text-[15px]"
            key={item}
            title="Tính năng sắp ra mắt"
          >
            {item}
            <small className="bg-app rounded-full px-2 py-0.5 text-[11px] font-semibold">
              Sắp có
            </small>
          </span>
        ))}
      </nav>
      <button
        className="border-line bg-paper text-muted hover:border-danger/40 hover:bg-danger-soft hover:text-danger mt-5 cursor-pointer rounded-lg border px-4 py-3 text-left text-[15px] font-semibold"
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
        className={`bg-paper text-ink hover:border-brand/50 flex w-36 cursor-pointer items-center justify-between gap-2 rounded-xl border px-3 py-2.5 text-left text-sm font-semibold shadow-sm active:transform-none sm:w-60 sm:gap-3 sm:px-4 sm:py-3 sm:text-[15px] lg:w-72 ${open ? "border-brand ring-brand/15 ring-4" : "border-line"}`}
        onClick={() => setOpen((current) => !current)}
        type="button"
      >
        <span className="truncate">{workspace.activeWorkspace.workspaceName}</span>
        <svg
          aria-hidden="true"
          className={`size-4 shrink-0 transition duration-200 ${open ? "rotate-180" : ""}`}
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
      <AnimatePresence>
        {open && (
          <motion.div
            animate={{ opacity: 1, scale: 1, y: 0 }}
            aria-label="Các không gian làm việc"
            className="border-line bg-paper absolute right-0 top-full z-50 mt-2 w-[min(18rem,calc(100vw-1.5rem))] origin-top-right overflow-hidden rounded-xl border p-1.5 shadow-xl"
            exit={{ opacity: 0, scale: 0.96, y: -4 }}
            initial={{ opacity: 0, scale: 0.96, y: -4 }}
            role="listbox"
            transition={{ duration: 0.14, ease: [0.2, 0, 0, 1] }}
          >
            {workspace.availableWorkspaces.map((item) => {
              const selected = item.workspaceId === workspace.activeWorkspace?.workspaceId;
              return (
                <button
                  aria-selected={selected}
                  className={`min-h-13 flex w-full cursor-pointer items-center gap-3 rounded-lg px-4 py-3 text-left text-[15px] font-semibold transition ${selected ? "bg-brand-soft text-brand" : "text-ink hover:bg-app active:bg-brand-soft/60"}`}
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
          </motion.div>
        )}
      </AnimatePresence>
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
