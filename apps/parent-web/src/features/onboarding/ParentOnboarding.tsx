import { Link } from "react-router-dom";
import { motion, useReducedMotion } from "framer-motion";

export function ParentOnboarding() {
  const reducedMotion = useReducedMotion();
  return (
    <motion.section
      className="w-full max-w-3xl space-y-6"
      initial={reducedMotion ? false : { opacity: 0, y: 18 }}
      animate={{ opacity: 1, y: 0 }}
    >
      <h1 className="font-serif text-4xl font-medium md:text-5xl">Liên kết tài khoản của con</h1>
      <div className="border-line bg-paper space-y-5 rounded-xl border p-6">
        <h2 className="text-xl font-semibold">Chưa có học sinh nào được liên kết</h2>
        <ol className="list-decimal space-y-3 pl-6">
          <li>Con tạo tài khoản hoặc đăng nhập vào TeachMate Student.</li>
          <li>
            Con mở mục Liên kết phụ huynh và gửi lời mời tới email tài khoản của bạn. Sau đó bạn xác
            minh email và chấp nhận lời mời bằng liên kết hoặc mã được gửi.
          </li>
        </ol>
        <Link to="/guardian-links/accept" className="action-link text-brand inline-block">
          Liên kết con
        </Link>
      </div>
    </motion.section>
  );
}
