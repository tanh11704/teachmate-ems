import { NavLink, Outlet } from "react-router-dom";
import { AccountAvatarButton } from "@teachmate/auth/react";
import { ActiveIndicator } from "@teachmate/ui";

const apiBaseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";

const items = [
  ["/", "Tổng quan"],
  ["/roles", "Vai trò & quyền"],
  ["/accounts", "Tài khoản"],
  ["/tenants", "Tenant & tài khoản"],
  ["/moderation", "Kiểm duyệt"],
  ["/audit", "Nhật ký quyền"],
  ["/audit-trail", "Truy vết hệ thống"],
  ["/curriculum", "Chương trình chuẩn"],
  ["/plans", "Gói dịch vụ"],
  ["/subscriptions", "Đăng ký dịch vụ"],
  ["/feature-flags", "Cờ tính năng"],
] as const;

export function AdminLayout() {
  return (
    <div className="bg-app text-ink min-h-screen lg:grid lg:grid-cols-[264px_minmax(0,1fr)]">
      <aside className="border-line bg-paper border-b px-5 py-5 lg:min-h-screen lg:border-b-0 lg:border-r lg:px-6 lg:py-8">
        <div className="flex items-center justify-between gap-3">
          <a
            href="/"
            className="font-display flex items-center gap-3 rounded-lg text-xl font-bold no-underline hover:opacity-80"
          >
            <span className="twin-signal" aria-hidden="true" /> TeachMate
          </a>
          <AccountAvatarButton baseUrl={apiBaseUrl} />
        </div>
        <p className="text-muted mt-1 text-xs font-semibold uppercase tracking-[.15em]">
          Admin Console
        </p>
        <nav className="mt-6 flex flex-wrap gap-2 lg:mt-12 lg:grid">
          {items.map(([path, label]) => (
            <NavLink
              end={path === "/"}
              key={path}
              to={path}
              className={({ isActive }) =>
                `focus-visible:ring-brand/30 relative isolate cursor-pointer whitespace-nowrap rounded-xl px-3 py-2.5 text-sm font-semibold no-underline focus-visible:ring-4 active:scale-[0.98] ${isActive ? "text-brand" : "text-muted hover:bg-app hover:text-ink"}`
              }
            >
              {({ isActive }) => (
                <>
                  {isActive && <ActiveIndicator layoutId="admin-navigation-active" />}
                  {label}
                </>
              )}
            </NavLink>
          ))}
        </nav>
        <button
          type="button"
          onClick={logoutCompletely}
          className="border-line text-muted hover:border-danger/40 hover:bg-danger-soft hover:text-danger mt-6 cursor-pointer rounded-xl border px-3 py-2 text-sm font-semibold"
        >
          Đăng xuất
        </button>
      </aside>
      <main className="min-w-0 p-5 md:p-10">
        <Outlet />
      </main>
    </div>
  );
}

function logoutCompletely() {
  const authUrl = import.meta.env.VITE_AUTH_WEB_URL ?? "http://localhost:5176";
  window.location.assign(`${authUrl}/logout`);
}
