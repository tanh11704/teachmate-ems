import { NavLink, Outlet } from "react-router-dom";
import { useAuthSession } from "@teachmate/auth/react";

export function TeacherLayout() {
  const auth = useAuthSession();
  return (
    <div className="bg-app text-ink grid min-h-screen md:grid-cols-[240px_1fr]">
      <aside className="border-line bg-paper hidden border-r px-5 py-7 md:block">
        <a
          className="font-display text-ink flex items-center gap-3 text-xl font-semibold no-underline"
          href="/"
        >
          <span className="twin-signal" aria-hidden="true" /> ExamTwin
          <small className="sr-only">Educator</small>
        </a>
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
          {["Ngân hàng câu hỏi", "Bài đánh giá", "Báo cáo"].map((item) => (
            <span className="text-muted rounded-md px-3 py-2.5 text-sm" key={item}>
              {item}
            </span>
          ))}
          <button
            className="border-line bg-paper text-muted hover:bg-app hover:text-ink mt-4 cursor-pointer rounded-md border px-3 py-2.5 text-left text-sm font-semibold transition-colors"
            type="button"
            onClick={() => auth?.logout()}
          >
            Đăng xuất
          </button>
        </nav>
      </aside>
      <main className="p-5 md:p-16">
        <Outlet />
      </main>
    </div>
  );
}
