import { BrowserRouter, Route, Routes } from "react-router-dom";
import { StudentLayout } from "../layouts/StudentLayout";

function Dashboard() {
  return (
    <section className="student-card">
      <span className="tag">Chào buổi sáng 👋</span>
      <h1>Sẵn sàng chinh phục bài học hôm nay?</h1>
      <p>Bạn có 2 bài tập đang chờ và một chuỗi học tập 7 ngày.</p>
      <button>Bắt đầu học</button>
    </section>
  );
}

export function AppRouter() {
  return (
    <BrowserRouter>
      <Routes>
        <Route element={<StudentLayout />}>
          <Route index element={<Dashboard />} />
        </Route>
      </Routes>
    </BrowserRouter>
  );
}
