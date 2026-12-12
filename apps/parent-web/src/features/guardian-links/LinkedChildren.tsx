import { ParentOnboarding } from "../onboarding/ParentOnboarding";
import { useState } from "react";
import { Link } from "react-router-dom";
import { useAuthSession } from "@teachmate/auth/react";
import type { LoginSession } from "@teachmate/auth";
import { AnimatePresence } from "framer-motion";
import { ConfirmDialog } from "@teachmate/ui";
import { useLinkedChildren } from "./useLinkedChildren";
export function LinkedChildren() {
  const session = useAuthSession()?.session;
  return session ? (
    <ChildrenList key={session.user.id} session={session} />
  ) : (
    <p>Vui lòng đăng nhập bằng tài khoản phụ huynh.</p>
  );
}
export function ChildrenList({ session }: { session: LoginSession }) {
  const state = useLinkedChildren(session);
  const [selected, setSelected] = useState<string | null>(null),
    [reason, setReason] = useState("");
  if (!state.allowed) return <p>Bạn không có quyền phụ huynh để xem học sinh liên kết.</p>;
  return (
    <section className="w-full max-w-3xl space-y-5">
      {(state.loading || state.error || state.data.length > 0) && (
        <h1 className="text-3xl font-bold">Con đã liên kết</h1>
      )}
      {(state.error || state.data.length > 0) && (
        <Link className="action-link text-brand inline-block" to="/guardian-links/accept">
          Liên kết con
        </Link>
      )}
      {state.error && (
        <p role="alert" className="bg-danger-soft text-danger rounded-md p-3">
          {state.error}
        </p>
      )}
      {state.loading ? (
        <p aria-busy="true" role="status">
          Đang tải…
        </p>
      ) : state.error ? null : state.data.length === 0 ? (
        <ParentOnboarding />
      ) : (
        <div className="grid gap-4 sm:grid-cols-2">
          {state.data.map((child) => (
            <article
              key={child.linkId}
              className="border-line bg-paper min-w-0 rounded-xl border p-5 sm:p-6"
            >
              <h2 className="break-words text-xl font-semibold">
                {child.studentDisplayName || "Chưa cập nhật tên"}
              </h2>
              <p className="text-muted mt-2">Liên kết từ {date(child.linkedAt)}</p>
              <div className="mt-4 flex flex-wrap items-center gap-4">
                <Link
                  className="action-link text-brand"
                  to={`/children/${encodeURIComponent(child.studentId)}/consent`}
                >
                  Quản lý đồng ý
                </Link>
                <button
                  type="button"
                  className="action-link text-danger"
                  disabled={state.busy}
                  onClick={() => {
                    setSelected(child.linkId);
                    setReason("");
                  }}
                >
                  Hủy liên kết
                </button>
              </div>
            </article>
          ))}
        </div>
      )}
      <AnimatePresence>
        {selected && (
          <ConfirmDialog
            title="Hủy liên kết với con?"
            description="Bạn sẽ không thể xem dữ liệu của học sinh sau khi hủy. Lịch sử liên kết vẫn được lưu."
            confirmLabel="Hủy liên kết"
            warning
            busy={state.busy}
            onCancel={() => setSelected(null)}
            onConfirm={() => {
              void state.revoke(selected, reason).then((ok) => {
                if (ok) setSelected(null);
              });
            }}
          >
            <label className="mt-4 block">
              Lý do (không bắt buộc)
              <textarea
                className="border-line focus:border-brand mt-2 w-full rounded-md border p-3"
                maxLength={500}
                value={reason}
                disabled={state.busy}
                onChange={(e) => setReason(e.target.value)}
              />
            </label>
            {state.error && (
              <p role="alert" className="text-danger mt-3">
                {state.error}
              </p>
            )}
          </ConfirmDialog>
        )}
      </AnimatePresence>
    </section>
  );
}
function date(value: string) {
  return new Intl.DateTimeFormat("vi-VN", { timeZone: "Asia/Ho_Chi_Minh" }).format(new Date(value));
}
