import { NavLink, Outlet } from "react-router-dom";
import { AccountAvatarButton } from "@teachmate/auth/react";
import { ActiveIndicator } from "@teachmate/ui";
import { AccountSafetyMenu } from "../../features/abuse-reports/AccountSafetyMenu";

const apiBaseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";

export function ParentLayout() {
  return (
    <div className="bg-app text-ink min-h-screen">
      <header className="mx-auto flex max-w-6xl flex-wrap items-center justify-between gap-4 px-6 py-7">
        <a
          className="font-display text-ink flex items-center gap-3 rounded-lg text-xl font-semibold no-underline hover:opacity-80"
          href="/"
        >
          <span className="twin-signal" aria-hidden="true" /> TeachMate{" "}
          <small className="text-muted font-medium">Family</small>
        </a>
        <nav className="flex flex-wrap items-center gap-2">
          <AccountAvatarButton baseUrl={apiBaseUrl} />
          <AccountSafetyMenu />
          <NavLink
            className={({ isActive }) =>
              `relative isolate rounded-md px-3 py-2 no-underline active:scale-[0.97] ${isActive ? "text-brand font-semibold" : "text-muted hover:bg-paper hover:text-ink"}`
            }
            end
            to="/"
          >
            {({ isActive }) => (
              <>
                Tổng quan
                {isActive && (
                  <ActiveIndicator
                    className="bg-brand inset-x-3! top-auto! h-0.5 rounded-full"
                    layoutId="parent-navigation-active"
                  />
                )}
              </>
            )}
          </NavLink>
          <NavLink
            className="action-link text-brand rounded-md px-3 py-2"
            to="/guardian-links/accept"
          >
            Liên kết con
          </NavLink>
          <NavLink
            className="action-link text-brand rounded-md px-3 py-2"
            to="/notification-preferences"
          >
            Tùy chọn thông báo
          </NavLink>
          {["Kết quả", "Lịch học"].map((item) => (
            <span
              aria-disabled="true"
              className="text-muted/60 cursor-not-allowed px-3 py-2"
              key={item}
              title="Tính năng sắp ra mắt"
            >
              {item}
            </span>
          ))}
          <button
            className="border-line bg-paper text-muted hover:border-danger/40 hover:bg-danger-soft hover:text-danger cursor-pointer rounded-lg border px-3 py-2 font-semibold"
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
