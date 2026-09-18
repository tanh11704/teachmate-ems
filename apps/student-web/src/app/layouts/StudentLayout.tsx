import { NavLink, Outlet } from "react-router-dom";

export function StudentLayout() {
  return (
    <div className="student-shell">
      <header>
        <a href="/">
          TeachMate <small>Student</small>
        </a>
        <nav>
          <NavLink to="/">Hôm nay</NavLink>
          <span>Bài tập</span>
          <span>Tiến độ</span>
        </nav>
      </header>
      <main>
        <Outlet />
      </main>
    </div>
  );
}
