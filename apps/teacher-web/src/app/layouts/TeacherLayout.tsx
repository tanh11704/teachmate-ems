import { NavLink, Outlet } from "react-router-dom";
import { AccountAvatarButton, useActiveWorkspace } from "@teachmate/auth/react";

const apiBaseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";

export function TeacherLayout() {
  const workspace = useActiveWorkspace();
  return (
    <div className="bg-app text-ink grid min-h-screen md:grid-cols-[240px_1fr]">
      <aside className="border-line bg-paper hidden min-w-0 overflow-hidden border-r px-5 py-7 md:block">
        <div className="flex items-center justify-between gap-3">
          <a
            className="font-display text-ink flex min-w-0 items-center gap-3 text-xl font-semibold no-underline"
            href="/"
          >
            <span className="twin-signal" aria-hidden="true" /> ExamTwin
            <small className="sr-only">Educator</small>
          </a>
          <AccountAvatarButton baseUrl={apiBaseUrl} />
        </div>
        <label className="text-muted mt-8 block min-w-0 text-xs font-bold uppercase tracking-[.08em]">
          Không gian làm việc
          <select
            className="border-line bg-paper text-ink focus:border-brand mt-2 block w-full min-w-0 max-w-full cursor-pointer truncate rounded-xl border px-3 py-3 text-sm font-semibold normal-case tracking-normal outline-none"
            value={workspace?.activeWorkspace?.workspaceId ?? ""}
            onChange={(event) => workspace?.selectWorkspace(event.target.value)}
          >
            {workspace?.availableWorkspaces.map((item) => (
              <option key={item.workspaceId} value={item.workspaceId}>
                {item.workspaceName}
              </option>
            ))}
          </select>
          {workspace?.activeWorkspace && (
            <span className="text-brand mt-2 block truncate text-[11px] font-semibold normal-case tracking-normal">
              {workspace.activeWorkspace.workspaceType === "ORGANIZATION"
                ? "Workspace tổ chức"
                : "Workspace cá nhân"}
            </span>
          )}
        </label>
        <nav className="mt-12 grid gap-2">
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
          {["Ngân hàng câu hỏi", "Bài đánh giá", "Báo cáo"].map((item) => (
            <span className="text-muted rounded-md px-3 py-2.5 text-sm" key={item}>
              {item}
            </span>
          ))}
          <button
            className="border-line bg-paper text-muted hover:bg-app hover:text-ink mt-4 cursor-pointer rounded-md border px-3 py-2.5 text-left text-sm font-semibold transition-colors"
            type="button"
            onClick={logoutCompletely}
          >
            Đăng xuất
          </button>
        </nav>
      </aside>
      <main className="p-5 md:p-16">
        <Outlet key={workspace?.activeWorkspace?.workspaceId ?? "no-workspace"} />
      </main>
    </div>
  );
}

function logoutCompletely() {
  const authUrl = import.meta.env.VITE_AUTH_WEB_URL ?? "http://localhost:5176";
  window.location.assign(`${authUrl}/logout`);
}
