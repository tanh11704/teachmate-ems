import { useState } from "react";
import { useAuthSession } from "@teachmate/auth/react";
import type { LoginSession } from "@teachmate/auth";
import { AnimatePresence } from "framer-motion";
import { ConfirmDialog } from "@teachmate/ui";
import { ConsentStatusCard } from "../guardian-consent/ConsentStatusCard";
import { useGuardianLinks } from "./useGuardianLinks";
export function GuardianLinks() {
  const s = useAuthSession()?.session;
  return s ? <GuardianLinksContent key={s.user.id} session={s} /> : <p>Vui lòng đăng nhập.</p>;
}
export function GuardianLinksContent({ session }: { session: LoginSession }) {
  const state = useGuardianLinks(session);
  const [email, setEmail] = useState(""),
    [selected, setSelected] = useState<string | null>(null),
    [reason, setReason] = useState("");
  if (!state.allowed) return <p>Bạn không có quyền mời phụ huynh liên kết.</p>;
  return (
    <section className="w-full max-w-3xl space-y-6">
      <h1 className="text-3xl font-bold">Liên kết phụ huynh</h1>
      <ConsentStatusCard session={session} />
      <form
        className="border-line bg-paper flex flex-wrap items-end gap-3 rounded-xl border p-5 sm:p-6"
        onSubmit={(e) => {
          e.preventDefault();
          void state.invite(email).then((ok) => {
            if (ok) setEmail("");
          });
        }}
      >
        <label className="min-w-0 flex-1">
          Email phụ huynh
          <input
            className="border-line focus:border-brand mt-2 w-full rounded-md border p-3"
            type="email"
            required
            maxLength={254}
            placeholder="phuhuynh@example.com"
            value={email}
            disabled={state.busy}
            onChange={(e) => setEmail(e.target.value)}
          />
        </label>
        <button
          type="submit"
          className="bg-brand focus-visible:outline-brand w-full rounded-md px-5 py-3 font-semibold text-white focus-visible:outline-2 enabled:hover:brightness-95 disabled:opacity-60 sm:w-auto"
          disabled={state.busy}
        >
          {state.busy ? "Đang gửi…" : "Gửi lời mời"}
        </button>
        <p className="text-muted w-full text-sm">
          Mã xác nhận chỉ gửi qua email phụ huynh. Bạn sẽ không nhận được mã hoặc link xác nhận.
        </p>
      </form>
      {state.notice && <p role="status">{state.notice}</p>}
      {state.error && (
        <p role="alert" className="bg-danger-soft text-danger rounded-md p-3">
          {state.error}
        </p>
      )}
      {state.loading ? (
        <p aria-busy="true">Đang tải…</p>
      ) : (
        <>
          <div className="space-y-3">
            <h2 className="text-xl font-semibold">Lời mời</h2>
            {!state.data?.invitations.length && <p>Chưa có lời mời liên kết.</p>}
            {state.data?.invitations.map((i) => (
              <article key={i.id} className="border-line bg-paper min-w-0 rounded-xl border p-5">
                <p className="break-words font-semibold">{i.parentEmail}</p>
                <p className="text-muted">
                  {status[i.status]} · Hết hạn {date(i.expiresAt)}
                </p>
                {i.status === "PENDING" && (
                  <button
                    type="button"
                    className="action-link text-danger mt-3"
                    disabled={state.busy}
                    onClick={() => {
                      void state.revokeInvitation(i.id);
                    }}
                  >
                    Thu hồi
                  </button>
                )}
              </article>
            ))}
          </div>
          <div className="space-y-3">
            <h2 className="text-xl font-semibold">Phụ huynh đã liên kết</h2>
            {!state.data?.links.some((l) => l.status === "ACTIVE") && (
              <p>Chưa có phụ huynh đã liên kết.</p>
            )}
            {state.data?.links
              .filter((l) => l.status === "ACTIVE")
              .map((l) => (
                <article key={l.linkId} className="border-line bg-paper rounded-xl border p-5">
                  <h3 className="break-words font-semibold">
                    {l.counterpartDisplayName || "Chưa cập nhật tên"}
                  </h3>
                  <p>Liên kết từ {date(l.linkedAt)}</p>
                  <button
                    type="button"
                    className="action-link text-danger mt-3"
                    disabled={state.busy}
                    onClick={() => {
                      setSelected(l.linkId);
                      setReason("");
                    }}
                  >
                    Hủy liên kết
                  </button>
                </article>
              ))}
          </div>
          <details className="border-line border-t pt-4">
            <summary className="cursor-pointer font-semibold">Lịch sử hủy liên kết</summary>
            {state.data?.links
              .filter((l) => l.status === "REVOKED")
              .map((l) => (
                <p key={l.linkId} className="mt-3 break-words">
                  {l.counterpartDisplayName || "Chưa cập nhật tên"} ·{" "}
                  {l.revokedAt ? date(l.revokedAt) : ""} ·{" "}
                  {l.revokedByRole === "PARENT" ? "Phụ huynh" : "Học sinh"}
                  {l.reason ? ` · ${l.reason}` : ""}
                </p>
              ))}
          </details>
        </>
      )}
      <AnimatePresence>
        {selected && (
          <ConfirmDialog
            title="Hủy liên kết phụ huynh?"
            description="Phụ huynh sẽ mất quyền xem dữ liệu của bạn ngay sau khi hủy. Lịch sử vẫn được lưu."
            confirmLabel="Hủy liên kết"
            warning
            busy={state.busy}
            onCancel={() => setSelected(null)}
            onConfirm={() => {
              void state.revokeLink(selected, reason).then((ok) => {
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
const status = {
  PENDING: "Chờ chấp thuận",
  ACCEPTED: "Đã chấp thuận",
  REVOKED: "Đã thu hồi",
  EXPIRED: "Đã hết hạn",
};
function date(v: string) {
  return new Date(v).toLocaleString("vi-VN", { timeZone: "Asia/Ho_Chi_Minh" });
}
