import { useState } from "react";
import { useAuthSession } from "@teachmate/auth/react";
import { Button } from "@teachmate/ui";
import type { LoginSession } from "@teachmate/auth";
import { useNotificationPreferences } from "./useNotificationPreferences";
import { preferenceAssets } from "./assets";
const labels = {
  ASSIGNMENT: "Bài được giao",
  RESULT: "Kết quả học tập",
  RISK: "Cảnh báo học tập",
  REPORT: "Báo cáo",
};
export function NotificationPreferencesPage() {
  const session = useAuthSession()?.session;
  const membership = session?.user.memberships.find((item) =>
    item.permissions.includes("CHILD_PROGRESS_READ"),
  );
  if (!session || !membership)
    return <p role="alert">Bạn cần tư cách thành viên đang hoạt động để thay đổi tùy chọn.</p>;
  return (
    <PreferencesContent
      key={`${session.user.id}:${membership.workspaceId}`}
      session={session}
      tenantId={membership.workspaceId}
    />
  );
}
export function PreferencesContent({
  session,
  tenantId,
}: {
  session: LoginSession;
  tenantId: string;
}) {
  const state = useNotificationPreferences(session, tenantId);
  return (
    <section className="w-full min-w-0 max-w-3xl space-y-5" aria-labelledby="preferences-title">
      <header className="border-line bg-paper grid min-w-0 gap-4 rounded-2xl border p-5 sm:grid-cols-[1fr_128px] sm:items-center sm:p-6">
        <div className="min-w-0 flex-1 space-y-2">
          <span className="text-brand inline-flex items-center gap-2 text-sm font-semibold">
            <Bell /> Theo nhịp của bạn
          </span>
          <h1 id="preferences-title" className="text-3xl font-bold">
            Tùy chọn thông báo
          </h1>
          <p className="text-muted">
            Chọn điều bạn muốn nhận. Lựa chọn được lưu theo tài khoản trên mọi thiết bị.
          </p>
        </div>
        <PreferenceIllustration />
      </header>
      <aside className="border-line bg-brand-soft space-y-2 rounded-xl border p-5">
        <h2 className="font-semibold">Bạn luôn có quyền lựa chọn</h2>
        <p className="text-muted text-sm">
          Mặc định bật thông báo trong ứng dụng và tắt email. Email chỉ gửi sau khi bạn bật, không
          gửi bù thông báo cũ. Email xác minh và lời mời vẫn hoạt động riêng.
        </p>
        <p className="text-muted text-sm">
          Thay đổi áp dụng cho thông báo mới, không đổi quyền truy cập hoặc thời điểm công bố kết
          quả. Hiện có thông báo bài được giao. Bạn có thể lưu trước lựa chọn cho kết quả, cảnh báo
          và báo cáo khi các tính năng này ra mắt.
        </p>
      </aside>
      {state.loading ? (
        <p role="status" className="bg-paper rounded-xl p-5">
          Đang tải tùy chọn…
        </p>
      ) : state.error ? (
        <div className="border-danger bg-danger-soft space-y-3 rounded-xl border p-5">
          <p role="alert">{state.error}</p>
          <Button
            className="border-line bg-paper enabled:hover:bg-brand-soft min-h-11 rounded-lg border px-4 py-2 font-semibold"
            onClick={state.reload}
          >
            Thử lại
          </Button>
        </div>
      ) : state.values.length === 0 ? (
        <div className="border-line bg-paper space-y-3 rounded-xl border p-5">
          <p>Chưa tải được danh sách tùy chọn.</p>
          <Button
            className="border-line bg-paper enabled:hover:bg-brand-soft min-h-11 rounded-lg border px-4 py-2 font-semibold"
            onClick={state.reload}
          >
            Tải lại
          </Button>
        </div>
      ) : (
        <div className="space-y-3">
          {state.values.map((value) => (
            <article
              key={value.type}
              className="border-line bg-paper min-w-0 space-y-4 rounded-xl border p-5"
            >
              <div className="flex flex-wrap items-center justify-between gap-2">
                <h2 className="flex items-center gap-2 text-lg font-semibold">
                  <Bell /> {labels[value.type]}
                </h2>
                <span className="bg-brand-soft text-brand rounded-full px-3 py-1 text-xs">
                  Tùy chọn
                </span>
              </div>
              <div className="grid min-w-0 gap-3 sm:grid-cols-2">
                {(["inApp", "email"] as const).map((channel) => (
                  <Button
                    key={channel}
                    type="button"
                    aria-pressed={value[channel]}
                    aria-label={`${labels[value.type]} · ${channel === "inApp" ? "Trong ứng dụng" : "Email"}`}
                    disabled={state.pending}
                    onClick={() => void state.save({ ...value, [channel]: !value[channel] })}
                    className={`border-line enabled:hover:border-brand enabled:hover:bg-brand-soft min-h-11 w-full min-w-0 whitespace-normal break-words rounded-lg border px-4 py-3 text-sm font-semibold disabled:opacity-50 ${value[channel] ? "bg-brand-soft text-ink" : "bg-paper text-muted"}`}
                  >
                    <span>
                      {channel === "inApp" ? "Trong ứng dụng" : "Email"}:{" "}
                      {value[channel] ? "Bật" : "Tắt"}
                    </span>
                  </Button>
                ))}
              </div>
            </article>
          ))}
        </div>
      )}
      <p role="status" aria-live="polite" className="min-h-6 break-words text-sm">
        {state.pending ? "Đang lưu…" : state.result}
      </p>
    </section>
  );
}
function PreferenceIllustration() {
  const [failed, setFailed] = useState(false);
  return (
    <div
      aria-hidden="true"
      className="bg-brand-soft text-brand flex aspect-[3/2] w-32 shrink-0 items-center justify-center overflow-hidden rounded-xl"
    >
      {failed ? (
        <span className="text-4xl">✉</span>
      ) : (
        <img
          {...preferenceAssets.inbox}
          className="h-full w-full object-cover"
          onError={() => setFailed(true)}
        />
      )}
    </div>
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
