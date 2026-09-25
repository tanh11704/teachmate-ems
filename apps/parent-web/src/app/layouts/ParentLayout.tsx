import { NavLink, Outlet } from "react-router-dom";
import { AccountAvatarButton } from "@teachmate/auth/react";

const apiBaseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";

export function ParentLayout() {
  return (
    <div className="bg-app text-ink min-h-screen">
      <header className="mx-auto flex max-w-6xl items-center justify-between px-6 py-7">
        <a
          className="font-display text-ink flex items-center gap-3 text-xl font-semibold no-underline"
          href="/"
        >
          <span className="twin-signal" aria-hidden="true" /> ExamTwin{" "}
          <small className="text-muted font-medium">Family</small>
        </a>
        <nav className="hidden items-center gap-2 sm:flex">
          <AccountAvatarButton baseUrl={apiBaseUrl} />
          <NavLink
            className={({ isActive }) =>
              `px-3 py-2 no-underline ${isActive ? "border-brand text-brand border-b-2 font-semibold" : "text-muted"}`
            }
            to="/"
          >
            Tổng quan
          </NavLink>
          {["Kết quả", "Lịch học", "Thông báo"].map((item) => (
            <span className="text-muted px-3 py-2" key={item}>
              {item}
            </span>
          ))}
          <button
            className="border-line bg-paper text-muted cursor-pointer rounded-lg border px-3 py-2 font-semibold"
            type="button"
            onClick={logoutCompletely}
          >
            Đăng xuất
          </button>
        </nav>
      </header>
      <main className="mx-auto max-w-6xl px-6 py-12 md:py-20">
        <Outlet />
      </main>
    </div>
  );
}

function logoutCompletely() {
  const authUrl = import.meta.env.VITE_AUTH_WEB_URL ?? "http://localhost:5176";
  window.location.assign(`${authUrl}/logout`);
}
