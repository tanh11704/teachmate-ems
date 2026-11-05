import type { LoginSession } from "@teachmate/auth";
import { useAuthSession } from "@teachmate/auth/react";
import { motion, useReducedMotion } from "framer-motion";
import { Link, useNavigate } from "react-router-dom";
import { StudentJoinForm } from "../classrooms/StudentClassrooms";
import { useMyClassrooms } from "../classrooms/useMyClassrooms";

export function StudentHome() {
  const session = useAuthSession()?.session;
  if (
    !session ||
    !session.user.memberships.some((item) => item.roles.includes("STUDENT") && item.workspaceId)
  ) {
    return <p role="alert">Tài khoản chưa có quyền học sinh.</p>;
  }
  return <StudentHomeContent key={session.user.id} session={session} />;
}

function StudentHomeContent({ session }: { session: LoginSession }) {
  const { data, loading, error, refresh } = useMyClassrooms(session, 0);
  const navigate = useNavigate();
  const reducedMotion = useReducedMotion();
  return (
    <motion.section
      className="w-full max-w-3xl space-y-5"
      initial={reducedMotion ? false : { opacity: 0, scale: 0.96 }}
      animate={{ opacity: 1, scale: 1 }}
    >
      {loading ? (
        <p role="status">Đang tải…</p>
      ) : error ? (
        <div role="alert" className="space-y-3">
          <p>{error}</p>
          <button
            type="button"
            className="text-brand hover:bg-brand-soft rounded-md border px-4 py-2"
            onClick={refresh}
          >
            Thử lại
          </button>
        </div>
      ) : data?.totalItems === 0 ? (
        <>
          <h1 className="text-3xl font-bold">Bắt đầu bằng mã lớp</h1>
          <p className="text-muted">Nhập mã 8 ký tự giáo viên gửi cho bạn</p>
          <StudentJoinForm session={session} onJoined={() => navigate("/classrooms")} />
        </>
      ) : data ? (
        <>
          <h1 className="text-3xl font-bold">Lớp học của bạn</h1>
          <p className="text-muted">Có {data.totalItems} lớp trong danh sách của bạn.</p>
          <Link className="text-brand inline-block font-semibold underline" to="/classrooms">
            Xem lớp học
          </Link>
          <Link className="text-brand block underline" to="/classrooms">
            Tham gia lớp khác bằng mã lớp
          </Link>
        </>
      ) : null}
    </motion.section>
  );
}
