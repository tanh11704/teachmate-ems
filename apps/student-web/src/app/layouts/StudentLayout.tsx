import { NavLink, Outlet } from "react-router-dom";
import { useAuthSession } from "@teachmate/auth/react";

export function StudentLayout() {
  const auth = useAuthSession();
  return (
    <div className="min-h-screen bg-[radial-gradient(circle_at_top_left,#fef3c7,transparent_35%)] text-indigo-950">
      <header className="mx-auto flex max-w-6xl items-center justify-between p-6">
        <a className="text-[22px] font-black text-violet-700 no-underline" href="/">
          TeachMate <small className="text-amber-500">Student</small>
        </a>
        <nav className="hidden items-center gap-2 sm:flex">
          <NavLink
            className={({ isActive }) =>
              `rounded-full px-4 py-2 no-underline ${isActive ? "bg-violet-600 text-white" : "text-slate-500"}`
            }
            to="/"
          >
            Hôm nay
          </NavLink>
          <span className="rounded-full px-4 py-2 text-slate-500">Bài tập</span>
          <span className="rounded-full px-4 py-2 text-slate-500">Tiến độ</span>
          <button
            className="cursor-pointer rounded-full bg-violet-100 px-4 py-2 font-extrabold text-violet-700"
            type="button"
            onClick={() => auth?.logout()}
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
