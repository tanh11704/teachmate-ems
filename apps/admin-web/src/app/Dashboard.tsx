import { motion } from "framer-motion";

export function Dashboard() {
  return (
    <motion.section initial={{ opacity: 0, y: 16 }} animate={{ opacity: 1, y: 0 }}>
      <p className="text-brand text-xs font-bold uppercase tracking-[.18em]">Control plane</p>
      <h1 className="font-display mt-2 text-4xl font-bold">Tổng quan hệ thống</h1>
      <p className="text-muted mt-3 max-w-2xl">
        Quản lý tài khoản, vai trò và chính sách truy cập từ một không gian thống nhất.
      </p>
      <div className="mt-10 grid gap-4 md:grid-cols-3">
        {[
          ["Vai trò", "Thiết lập role theo từng portal"],
          ["Quyền", "Quản lý permission matrix"],
          ["Tài khoản", "Tìm theo email và đặt ngoại lệ"],
        ].map(([title, description]) => (
          <article key={title} className="border-line bg-paper rounded-2xl border p-6">
            <strong className="text-xl">{title}</strong>
            <p className="text-muted mt-2 text-sm">{description}</p>
          </article>
        ))}
      </div>
    </motion.section>
  );
}
