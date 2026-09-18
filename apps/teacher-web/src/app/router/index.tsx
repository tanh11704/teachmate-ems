import { BrowserRouter, Route, Routes } from "react-router-dom";
import { TeacherLayout } from "../layouts/TeacherLayout";

function Dashboard() {
  return (
    <section>
      <p className="eyebrow">Tổng quan hôm nay</p>
      <h1>Không gian làm việc của giáo viên</h1>
      <p className="lead">Quản lý lớp học, ngân hàng câu hỏi, bài đánh giá và tiến độ học tập.</p>
      <div className="cards">
        <article>
          <strong>4</strong>
          <span>Lớp đang giảng dạy</span>
        </article>
        <article>
          <strong>12</strong>
          <span>Bài cần chấm</span>
        </article>
        <article>
          <strong>3</strong>
          <span>Cảnh báo học tập</span>
        </article>
      </div>
    </section>
  );
}

export function AppRouter() {
  return (
    <BrowserRouter>
      <Routes>
        <Route element={<TeacherLayout />}>
          <Route index element={<Dashboard />} />
        </Route>
      </Routes>
    </BrowserRouter>
  );
}
