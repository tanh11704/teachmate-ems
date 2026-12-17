import { useState } from "react";
import { AnimatePresence, LayoutGroup, motion } from "framer-motion";
import { NavLink, Outlet } from "react-router-dom";
import { AccountAvatarButton } from "@teachmate/auth/react";
import { AccountSafetyMenu } from "../../features/abuse-reports/AccountSafetyMenu";
import { ActiveIndicator, panelTransition } from "@teachmate/ui";

const apiBaseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";

export function StudentLayout() {
  const [menuOpen, setMenuOpen] = useState(false);
  return (
    <div className="bg-app text-ink min-h-screen">
      <header className="border-line mx-auto flex max-w-6xl flex-wrap items-center justify-between gap-x-3 gap-y-2 border-b px-6 py-5">
        <a
          className="font-display text-ink flex items-center gap-3 rounded-lg text-xl font-semibold no-underline hover:opacity-80"
          href="/"
        >
          <span className="twin-signal" aria-hidden="true" /> TeachMate{" "}
          <small className="text-muted text-sm font-medium">Student</small>
        </a>
        <button
          type="button"
          className={`focus-visible:outline-ink rounded-md border px-3 py-2 font-semibold sm:hidden ${menuOpen ? "border-brand bg-brand-soft text-ink" : "border-line text-muted hover:bg-paper hover:text-ink"}`}
          aria-expanded={menuOpen}
          aria-controls="student-navigation"
          onClick={() => setMenuOpen((open) => !open)}
        >
          {menuOpen ? "Đóng" : "Menu"}
        </button>
        <LayoutGroup id="student-desktop-navigation">
          <nav
            aria-label="Điều hướng học sinh"
            className="hidden flex-wrap items-center gap-2 sm:flex lg:gap-1"
          >
            <StudentNavigationItems />
          </nav>
        </LayoutGroup>
        <AnimatePresence initial={false}>
          {menuOpen && (
            <motion.nav
              animate={{ height: "auto", opacity: 1 }}
              aria-label="Điều hướng học sinh"
              className="w-full overflow-hidden sm:hidden"
              exit={{ height: 0, opacity: 0 }}
              id="student-navigation"
              initial={{ height: 0, opacity: 0 }}
              transition={panelTransition}
            >
              <LayoutGroup id="student-mobile-navigation">
                <div className="flex flex-wrap items-center gap-2 pt-4">
                  <StudentNavigationItems onNavigate={() => setMenuOpen(false)} />
                </div>
              </LayoutGroup>
            </motion.nav>
          )}
        </AnimatePresence>
      </header>
      <main className="grid min-h-[calc(100vh-90px)] place-items-center p-6">
        <Outlet />
      </main>
    </div>
  );
}

function StudentNavigationItems({ onNavigate }: { onNavigate?: () => void }) {
  return (
    <>
      <AccountAvatarButton baseUrl={apiBaseUrl} />
      <AccountSafetyMenu />
      {(
        [
          ["/", "Hôm nay"],
          ["/classrooms", "Lớp học"],
          ["/assessments", "Bài tập"],
          ["/practice", "Luyện tập (Demo)"],
          ["/notifications", "Thông báo"],
          ["/notification-preferences", "Tùy chọn thông báo"],
          ["/guardians", "Phụ huynh"],
        ] as const
      ).map(([to, label]) => (
        <NavLink
          className={({ isActive }) =>
            `focus-visible:outline-ink relative isolate rounded-md px-4 py-2 font-medium no-underline active:scale-[0.97] lg:px-2.5 ${isActive ? "text-ink font-semibold" : "text-muted hover:bg-paper hover:text-ink"}`
          }
          end={to === "/"}
          key={to}
          onClick={onNavigate}
          to={to}
        >
          {({ isActive }) => (
            <>
              {isActive && <ActiveIndicator layoutId="student-navigation-active" />}
              {label}
            </>
          )}
        </NavLink>
      ))}
      <span
        aria-disabled="true"
        className="text-muted/60 cursor-not-allowed rounded-md px-4 py-2 lg:px-2.5"
        title="Tính năng sắp ra mắt"
      >
        Tiến độ
      </span>
      <button
        className="border-line bg-paper text-muted hover:border-danger/40 hover:bg-danger-soft hover:text-danger cursor-pointer rounded-md border px-4 py-2 font-semibold lg:px-3"
        type="button"
        onClick={logoutCompletely}
      >
        Đăng xuất
      </button>
    </>
  );
}

function logoutCompletely() {
  const authUrl = import.meta.env.VITE_AUTH_WEB_URL ?? "http://localhost:5176";
  window.location.assign(`${authUrl}/logout`);
}
