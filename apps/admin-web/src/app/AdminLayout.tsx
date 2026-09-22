import { useAuthSession } from "@teachmate/auth/react";
import { NavLink, Outlet } from "react-router-dom";

const items = [
  ["/", "Tổng quan"],
  ["/roles", "Vai trò & quyền"],
  ["/accounts", "Tài khoản"],
] as const;

export function AdminLayout() {
  const auth = useAuthSession();
  return (
    <div className="bg-app text-ink min-h-screen lg:grid lg:grid-cols-[264px_1fr]">
      <aside className="border-line bg-paper border-b px-5 py-5 lg:min-h-screen lg:border-b-0 lg:border-r lg:px-6 lg:py-8">
        <a href="/" className="font-display flex items-center gap-3 text-xl font-bold no-underline">
          <span className="twin-signal" aria-hidden="true" /> ExamTwin
        </a>
        <p className="text-muted mt-1 text-xs font-semibold uppercase tracking-[.15em]">
          Admin Console
        </p>
        <nav className="mt-6 flex gap-2 overflow-x-auto lg:mt-12 lg:grid">
          {items.map(([path, label]) => (
            <NavLink
              end={path === "/"}
              key={path}
              to={path}
              className={({ isActive }) =>
                `whitespace-nowrap rounded-xl px-3 py-2.5 text-sm font-semibold no-underline transition ${isActive ? "bg-brand-soft text-brand" : "text-muted hover:bg-app hover:text-ink"}`
              }
            >
              {label}
            </NavLink>
          ))}
        </nav>
        <button
          type="button"
          onClick={() => auth?.logout()}
          className="border-line text-muted mt-6 cursor-pointer rounded-xl border px-3 py-2 text-sm font-semibold lg:absolute lg:bottom-8"
        >
          Đăng xuất
        </button>
      </aside>
      <main className="p-5 md:p-10">
        <Outlet />
      </main>
    </div>
  );
}
