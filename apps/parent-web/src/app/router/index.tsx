import { BrowserRouter, Route, Routes } from "react-router-dom";
import { ParentLayout } from "../layouts/ParentLayout";

function Dashboard() {
  return (
    <section>
      <span className="overline">Báo cáo tuần này</span>
      <h1>An đang tiến bộ đều</h1>
      <p className="summary">Con đã hoàn thành 86% bài tập và cải thiện rõ nhất ở môn Toán.</p>
      <div className="progress">
        <span>Tiến độ học tập</span>
        <strong>86%</strong>
        <i />
      </div>
    </section>
  );
}

export function AppRouter() {
  return (
    <BrowserRouter>
      <Routes>
        <Route element={<ParentLayout />}>
          <Route index element={<Dashboard />} />
        </Route>
      </Routes>
    </BrowserRouter>
  );
}
