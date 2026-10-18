import { useEffect, useState, type SyntheticEvent } from "react";
import type { LoginSession } from "@teachmate/auth";
import { useJoinSettings } from "./useJoinSettings";
type Props = {
  session: LoginSession;
  tenantId: string;
  classroomId: string;
  onCodeChange: (code: string) => void;
};
export function JoinControls(props: Props) {
  const [open, setOpen] = useState(false);
  return (
    <details
      className="border-line mt-4 border-t pt-4"
      onToggle={(event) => setOpen(event.currentTarget.open)}
    >
      <summary className="cursor-pointer font-semibold">Cấu hình tham gia lớp</summary>
      {open && <ControlsForm {...props} />}
    </details>
  );
}
export function ControlsForm({ session, tenantId, classroomId, onCodeChange }: Props) {
  const { settings, busy, error, message, savePolicy, rotate } = useJoinSettings(
    session,
    tenantId,
    classroomId,
    onCodeChange,
  );
  const [now, setNow] = useState(Date.now);
  useEffect(() => {
    const timer = window.setInterval(() => setNow(Date.now()), 1000);
    return () => window.clearInterval(timer);
  }, []);
  const stopped = Boolean(
    settings?.joinCodeExpiresAt && Date.parse(settings.joinCodeExpiresAt) <= now,
  );
  function submit(event: SyntheticEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    const capacity = String(form.get("capacity") ?? "").trim();
    const expiry = String(form.get("expiry") ?? "");
    void savePolicy({
      capacity: capacity ? Number(capacity) : null,
      joinCodeExpiresAt: expiry ? new Date(expiry).toISOString() : null,
    });
  }
  return (
    <div className="mt-3 space-y-3">
      {error && <p role="alert">{error}</p>}
      {message && <p role="status">{message}</p>}
      {!settings ? (
        !error && <p>Đang tải cấu hình…</p>
      ) : (
        <>
          <p role="status">{stopped ? "Đang dừng nhận học sinh" : "Đang nhận học sinh bằng mã"}</p>
          {stopped && (
            <p className="text-muted">
              Đổi mã không mở lại lớp. Chọn “Mở lại” để bỏ thời hạn đã hết; giới hạn sĩ số vẫn áp
              dụng.
            </p>
          )}
          <form
            key={`${settings.capacity}:${settings.joinCodeExpiresAt}`}
            onSubmit={submit}
            className="space-y-3"
          >
            <label className="block">
              Sĩ số tối đa
              <input
                name="capacity"
                type="number"
                min={1}
                defaultValue={settings.capacity ?? ""}
                placeholder="Không giới hạn"
                className="border-line mt-1 w-full rounded-md border p-2"
                disabled={busy}
              />
            </label>
            <label className="block">
              Mã hết hạn lúc (giờ trên thiết bị của bạn)
              <input
                name="expiry"
                type="datetime-local"
                defaultValue={localDate(settings.joinCodeExpiresAt)}
                className="border-line mt-1 w-full rounded-md border p-2"
                disabled={busy}
              />
            </label>
            <button
              className="bg-brand rounded-md px-3 py-2 text-white disabled:opacity-50"
              disabled={busy}
              type="submit"
            >
              Lưu điều kiện
            </button>
          </form>
          <div className="flex flex-wrap gap-3">
            <button
              className="text-brand"
              type="button"
              disabled={busy}
              onClick={() => void rotate()}
            >
              Đổi mã tham gia
            </button>
            <button
              className="text-brand"
              type="button"
              disabled={busy}
              onClick={() =>
                void savePolicy({
                  capacity: settings.capacity,
                  joinCodeExpiresAt: stopped ? null : new Date().toISOString(),
                })
              }
            >
              {stopped ? "Mở lại" : "Dừng nhận học sinh ngay"}
            </button>
          </div>
        </>
      )}
    </div>
  );
}
function localDate(value: string | null) {
  if (!value) return "";
  const date = new Date(value);
  return new Date(date.getTime() - date.getTimezoneOffset() * 60000).toISOString().slice(0, 16);
}
