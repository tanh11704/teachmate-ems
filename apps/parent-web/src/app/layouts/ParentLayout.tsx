import { NavLink, Outlet } from "react-router-dom";
import { useAuthSession } from "@teachmate/auth/react";

export function ParentLayout() {
  const auth = useAuthSession();
  return (
    <div className="min-h-screen bg-emerald-50/50 text-emerald-950">
      <header className="mx-auto flex max-w-6xl items-center justify-between px-6 py-7">
        <a className="text-[21px] font-extrabold text-emerald-700 no-underline" href="/">
          TeachMate <small className="font-medium text-slate-500">Family</small>
        </a>
        <nav className="hidden items-center gap-2 sm:flex">
          <NavLink
            className={({ isActive }) =>
              `px-3 py-2 no-underline ${isActive ? "border-b-2 border-emerald-400 font-extrabold text-emerald-700" : "text-emerald-900/70"}`
            }
            to="/"
          >
            Tổng quan
          </NavLink>
          {["Kết quả", "Lịch học", "Thông báo"].map((item) => (
            <span className="px-3 py-2 text-emerald-900/70" key={item}>
              {item}
            </span>
          ))}
          <button
            className="cursor-pointer rounded-lg bg-emerald-100 px-3 py-2 font-bold text-emerald-800"
            type="button"
            onClick={() => auth?.logout()}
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
