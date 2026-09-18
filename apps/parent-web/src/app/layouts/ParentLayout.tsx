import { NavLink, Outlet } from "react-router-dom";

export function ParentLayout() {
  return (
    <div className="parent-shell">
      <header>
        <a href="/">
          TeachMate <small>Family</small>
        </a>
        <nav>
          <NavLink to="/">Tổng quan</NavLink>
          <span>Kết quả</span>
          <span>Lịch học</span>
          <span>Thông báo</span>
        </nav>
      </header>
      <main>
        <Outlet />
      </main>
    </div>
  );
}
