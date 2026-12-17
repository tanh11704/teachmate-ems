import { useEffect, useState, type ButtonHTMLAttributes } from "react";
import type { LoginSession } from "@teachmate/auth";
import { useAuthSession } from "@teachmate/auth/react";
import { Button as SharedButton } from "@teachmate/ui";
import { Link, useParams } from "react-router-dom";
import { notificationAssets } from "./assets";
import { clearNotificationPath } from "./returnPath";
import { useNotifications } from "./useNotifications";
export function NotificationPage() {
  useEffect(clearNotificationPath, []);
  const session = useAuthSession()?.session;
  const { id } = useParams();
  const membership = session?.user.memberships.find(
    (item) => item.roles.includes("STUDENT") && item.permissions.includes("OWN_PROGRESS_READ"),
  );
  if (!session || !membership)
    return <p role="alert">Bạn cần tư cách học sinh đang hoạt động để xem thông báo.</p>;
  return (
    <NotificationContent
      key={`${session.user.id}:${membership.workspaceId}:${id ?? "inbox"}`}
      session={session}
      tenantId={membership.workspaceId}
      id={id}
    />
  );
}
export function NotificationContent({
  session,
  tenantId,
  id,
}: {
  session: LoginSession;
  tenantId: string;
  id?: string;
}) {
  const state = useNotifications(session, tenantId, id);
  return (
    <section className="w-full min-w-0 max-w-3xl space-y-5" aria-labelledby="notification-title">
      <header className="border-line bg-paper grid min-w-0 gap-4 rounded-2xl border p-5 sm:grid-cols-[1fr_160px] sm:items-center sm:p-6">
        <div className="min-w-0 space-y-2">
          <span className="text-ink inline-flex items-center gap-2 text-sm font-semibold">
            <Bell /> Góc nhắc việc
          </span>
          <h1 id="notification-title" className="text-3xl font-bold">
            {id ? "Chi tiết thông báo" : "Thông báo của bạn"}
          </h1>
          <p className="text-muted">Theo dõi bài giáo viên giao, theo nhịp học của bạn.</p>
        </div>
        <InboxIllustration />
      </header>
      {id && (
        <Link
          to="/notifications"
          className="action-link text-ink hover:bg-brand-soft inline-flex rounded-md px-2 py-1 active:opacity-70"
        >
          ← Về hộp thông báo
        </Link>
      )}
      {state.loading ? (
        <div role="status" className="border-line bg-paper rounded-xl border p-6">
          Đang tải thông báo…
        </div>
      ) : state.error ? (
        <div className="border-danger bg-danger-soft space-y-3 rounded-xl border p-5">
          <p role="alert">{state.error}</p>
          <Button onClick={state.refresh}>Thử lại</Button>
        </div>
      ) : (
        <>
          {state.detail ? (
            <article className="border-line bg-paper space-y-4 rounded-xl border p-5 sm:p-6">
              <div className="flex flex-wrap items-center gap-2">
                <Bell />
                <Badge read={Boolean(state.detail.readAt)} />
                {state.detail.kind === "RESULT" && <KindBadge />}
              </div>
              <h2 className="break-words text-xl font-bold">{state.detail.title}</h2>
              <p className="text-muted text-sm">{time(state.detail.createdAt)}</p>
              <p className="break-words">{state.detail.body}</p>
              <p className="text-muted text-sm">{emailStatus[state.detail.emailStatus]}</p>
              <Button
                disabled={state.busy || Boolean(state.detail.readAt)}
                onClick={() => void state.markRead()}
              >
                {state.busy ? "Đang cập nhật…" : state.detail.readAt ? "Đã đọc" : "Đánh dấu đã đọc"}
              </Button>
            </article>
          ) : (
            state.inbox && (
              <div className="space-y-3">
                {state.inbox.items.length === 0 ? (
                  <div className="border-line bg-paper flex flex-col items-center gap-3 rounded-xl border p-8 text-center">
                    <Bell />
                    <h2 className="text-xl font-semibold">Bạn đã bắt kịp mọi việc</h2>
                    <p className="text-muted">
                      Khi giáo viên giao bài, thông báo sẽ xuất hiện tại đây.
                    </p>
                  </div>
                ) : (
                  state.inbox.items.map((item) => (
                    <article
                      key={item.id}
                      className="border-line bg-paper min-w-0 space-y-3 rounded-xl border p-5"
                    >
                      <div className="flex flex-wrap items-center justify-between gap-2">
                        <div className="flex flex-wrap items-center gap-2">
                          <Badge read={Boolean(item.readAt)} />
                          {item.kind === "RESULT" && <KindBadge />}
                        </div>
                        <time className="text-muted text-sm" dateTime={item.createdAt}>
                          {time(item.createdAt)}
                        </time>
                      </div>
                      <h2 className="break-words text-lg font-semibold">
                        <Link
                          className="action-link text-ink hover:bg-brand-soft rounded-md active:opacity-70"
                          to={`/notifications/${item.id}`}
                        >
                          {item.title}
                          <span className="sr-only"> lúc {time(item.createdAt)}</span>
                        </Link>
                      </h2>
                      {item.kind === "RESULT" && (
                        <p className="text-muted break-words text-sm">{item.body}</p>
                      )}
                      <p className="text-muted text-sm">{emailStatus[item.emailStatus]}</p>
                    </article>
                  ))
                )}
                <nav
                  aria-label="Phân trang thông báo"
                  className="flex flex-wrap items-center justify-between gap-3"
                >
                  <Button
                    disabled={state.page === 0}
                    onClick={() => state.setPage((value) => value - 1)}
                  >
                    Trang trước
                  </Button>
                  <span className="text-muted text-sm">Trang {state.page + 1}</span>
                  <Button
                    disabled={!state.inbox.hasNext}
                    onClick={() => state.setPage((value) => value + 1)}
                  >
                    Trang sau
                  </Button>
                </nav>
              </div>
            )
          )}
          <section
            aria-labelledby="email-title"
            className="border-line bg-paper space-y-3 rounded-xl border p-5"
          >
            <h2 id="email-title" className="flex items-center gap-2 text-lg font-semibold">
              <Bell /> Nhắc việc qua email
            </h2>
            <p className="text-muted text-sm">
              {state.emailOptIn ? "Đang bật" : "Đang tắt"} · Chỉ gửi tới email đã xác minh. Việc bật
              áp dụng cho bài được giao từ sau khi lưu.
            </p>
            <Button disabled={state.busy} onClick={() => void state.savePreference()}>
              {state.busy
                ? "Đang lưu…"
                : state.emailOptIn
                  ? "Tắt email bài giao"
                  : "Bật email bài giao"}
            </Button>
          </section>
          <p role="status" aria-live="polite" className="text-ink min-h-6 break-words text-sm">
            {state.result}
          </p>
        </>
      )}
    </section>
  );
}
function Badge({ read }: { read: boolean }) {
  return (
    <span
      className={`rounded-full px-3 py-1 text-xs font-semibold ${read ? "bg-app text-muted" : "bg-brand-soft text-brand"}`}
    >
      {read ? "Đã đọc" : "Chưa đọc"}
    </span>
  );
}
function KindBadge() {
  return (
    <span className="border-attention/45 bg-attention/20 text-ink rounded-full border px-2.5 py-0.5 text-xs font-semibold">
      Cập nhật điểm
    </span>
  );
}
function Bell() {
  return (
    <svg
      aria-hidden="true"
      className="text-brand h-5 w-5 shrink-0"
      fill="none"
      viewBox="0 0 24 24"
      stroke="currentColor"
      strokeWidth="1.8"
    >
      <path d="M18 8a6 6 0 0 0-12 0c0 7-3 7-3 9h18c0-2-3-2-3-9ZM10 21h4" />
    </svg>
  );
}
function InboxIllustration() {
  const [failed, setFailed] = useState(false);
  const image = notificationAssets.inbox;
  return (
    <div
      aria-hidden="true"
      className="bg-brand-soft text-brand flex aspect-[3/2] w-full max-w-40 items-center justify-center overflow-hidden rounded-xl"
    >
      {failed ? (
        <svg viewBox="0 0 120 80" className="h-full w-full" fill="none">
          <circle cx="60" cy="38" r="30" fill="currentColor" opacity=".08" />
          <path d="M28 31h64v39H28z" fill="currentColor" opacity=".18" />
          <path
            d="m28 31 32 25 32-25M28 70l22-21m42 21L70 49"
            stroke="currentColor"
            strokeWidth="3"
            strokeLinejoin="round"
          />
          <path
            d="M44 10h32v31L60 52 44 41z"
            fill="var(--paper)"
            stroke="currentColor"
            strokeWidth="2"
          />
          <path d="M51 22h18M51 29h18M51 36h10" stroke="currentColor" strokeWidth="2" />
        </svg>
      ) : (
        <img {...image} className="h-full w-full object-cover" onError={() => setFailed(true)} />
      )}
    </div>
  );
}
const emailStatus = {
  SKIPPED: "Email không được gửi",
  PENDING: "Email đang chờ gửi hoặc thử lại",
  SENT: "Email đã gửi",
  FAILED: "Email chưa gửi được sau các lần thử lại",
};
function time(value: string) {
  return new Intl.DateTimeFormat("vi-VN", {
    dateStyle: "medium",
    timeStyle: "short",
    timeZone: "Asia/Ho_Chi_Minh",
  }).format(new Date(value));
}

function Button({ className = "", ...props }: ButtonHTMLAttributes<HTMLButtonElement>) {
  return (
    <SharedButton
      {...props}
      className={`border-line bg-brand-soft text-ink enabled:hover:border-brand enabled:hover:bg-brand focus-visible:outline-ink min-h-11 rounded-lg border px-4 py-2 text-sm font-semibold disabled:opacity-50 ${className}`}
    />
  );
}
