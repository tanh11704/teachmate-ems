import { NavLink, Outlet } from "react-router-dom";
import { useAuthSession } from "@teachmate/auth/react";

export function TeacherLayout() {
  const auth = useAuthSession();
  return (
    <div className="grid min-h-screen bg-slate-50 text-slate-900 md:grid-cols-[260px_1fr]">
      <aside className="hidden bg-blue-950 px-6 py-8 text-white md:block">
        <a className="text-[22px] font-extrabold text-white no-underline" href="/">
          TeachMate{" "}
          <small className="mt-1 block text-[11px] uppercase tracking-[.16em] text-blue-300">
            Teacher
          </small>
        </a>
        <nav className="mt-12 grid gap-2">
          <NavLink
            className={({ isActive }) =>
              `rounded-lg px-3 py-2.5 no-underline ${isActive ? "bg-blue-700 text-white" : "text-slate-300"}`
            }
            to="/"
          >
            Tổng quan
          </NavLink>
          {["Lớp học", "Ngân hàng câu hỏi", "Bài đánh giá", "Báo cáo"].map((item) => (
            <span className="rounded-lg px-3 py-2.5 text-slate-300" key={item}>
              {item}
            </span>
          ))}
          <button
            className="mt-4 cursor-pointer rounded-lg border border-blue-800 bg-transparent px-3 py-2.5 text-left font-semibold text-blue-200 hover:bg-blue-900"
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
