import { NavLink, Outlet } from "react-router-dom";

export function TeacherLayout() {
  return (
    <div className="app-shell">
      <aside>
        <a className="brand" href="/">
          TeachMate <small>Teacher</small>
        </a>
        <nav>
          <NavLink to="/">Tổng quan</NavLink>
          <span>Lớp học</span>
          <span>Ngân hàng câu hỏi</span>
          <span>Bài đánh giá</span>
          <span>Báo cáo</span>
        </nav>
      </aside>
      <main>
        <Outlet />
      </main>
    </div>
  );
}
