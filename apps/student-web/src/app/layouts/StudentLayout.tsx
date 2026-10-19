import { useState } from "react";
import { NavLink, Outlet } from "react-router-dom";
import { AccountAvatarButton } from "@teachmate/auth/react";

const apiBaseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";

export function StudentLayout() {
  const [menuOpen, setMenuOpen] = useState(false);
  return (
    <div className="bg-app text-ink min-h-screen">
      <header className="border-line mx-auto flex max-w-6xl flex-wrap items-center justify-between border-b px-6 py-5">
        <a
          className="font-display text-ink flex items-center gap-3 text-xl font-semibold no-underline"
          href="/"
        >
          <span className="twin-signal" aria-hidden="true" /> ExamTwin{" "}
          <small className="text-muted text-sm font-medium">Student</small>
        </a>
        <button
          type="button"
          className="border-line rounded-md border px-3 py-2 sm:hidden"
          aria-expanded={menuOpen}
          aria-controls="student-navigation"
          onClick={() => setMenuOpen((open) => !open)}
        >
          Menu
        </button>
        <nav
          id="student-navigation"
          aria-label="Điều hướng học sinh"
          className={`${menuOpen ? "flex" : "hidden"} w-full flex-wrap items-center gap-2 pt-4 sm:flex sm:w-auto sm:pt-0`}
        >
          <AccountAvatarButton baseUrl={apiBaseUrl} />
          <NavLink
            className={({ isActive }) =>
              `rounded-md px-4 py-2 no-underline ${isActive ? "bg-brand-soft text-brand" : "text-muted"}`
            }
            end
            onClick={() => setMenuOpen(false)}
            to="/"
          >
            Hôm nay
          </NavLink>
          <NavLink
            className={({ isActive }) =>
              `rounded-md px-4 py-2 no-underline ${isActive ? "bg-brand-soft text-brand" : "text-muted"}`
            }
            onClick={() => setMenuOpen(false)}
            to="/classrooms"
          >
            Lớp học
          </NavLink>
          <span className="text-muted rounded-md px-4 py-2">Bài tập</span>
          <span className="text-muted rounded-md px-4 py-2">Tiến độ</span>
          <button
            className="border-line bg-paper text-muted cursor-pointer rounded-md border px-4 py-2 font-semibold"
            type="button"
            onClick={logoutCompletely}
          >
            Đăng xuất
          </button>
        </nav>
      </header>
      <main className="grid min-h-[calc(100vh-90px)] place-items-center p-6">
        <Outlet />
      </main>
    </div>
  );
}

function logoutCompletely() {
  const authUrl = import.meta.env.VITE_AUTH_WEB_URL ?? "http://localhost:5176";
  window.location.assign(`${authUrl}/logout`);
}
