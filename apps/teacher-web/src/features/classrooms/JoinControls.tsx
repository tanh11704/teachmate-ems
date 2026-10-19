import { useEffect, useState, type SyntheticEvent } from "react";
import { AnimatePresence, motion } from "framer-motion";
import type { LoginSession } from "@teachmate/auth";
import { ConfirmDialog } from "@teachmate/ui";
import { useJoinSettings } from "./useJoinSettings";
import { useExpiredAt } from "./useExpiredAt";
type Props = {
  session: LoginSession;
  tenantId: string;
  classroomId: string;
  onCodeChange: (code: string) => void;
  onSettingsChange?: () => void;
};
export function JoinControls(props: Props) {
  const [open, setOpen] = useState(false);
  return (
    <details
      className="border-line mt-4 border-t pt-4"
      onToggle={(event) => setOpen(event.currentTarget.open)}
    >
      <summary className="hover:text-brand cursor-pointer rounded-md font-semibold">
        Cấu hình tham gia lớp
      </summary>
      {open && <ControlsForm {...props} />}
    </details>
  );
}
export function ControlsForm({
  session,
  tenantId,
  classroomId,
  onCodeChange,
  onSettingsChange,
}: Props) {
  const { settings, busy, error, message, savePolicy, rotate } = useJoinSettings(
    session,
    tenantId,
    classroomId,
    onCodeChange,
  );
  const [capacity, setCapacity] = useState("");
  const [expiry, setExpiry] = useState("");
  const [validation, setValidation] = useState("");
  const [rotating, setRotating] = useState(false);
  useEffect(() => {
    if (settings) {
      setCapacity(settings.capacity?.toString() ?? "");
      setExpiry(localDate(settings.joinCodeExpiresAt));
    }
  }, [settings]);
  const stopped = useExpiredAt(settings?.joinCodeExpiresAt);
  async function save(nextCapacity: number | null, nextExpiry: string | null) {
    if (await savePolicy({ capacity: nextCapacity, joinCodeExpiresAt: nextExpiry }))
      onSettingsChange?.();
  }
  function submit(event: SyntheticEvent<HTMLFormElement>) {
    event.preventDefault();
    if (expiry && new Date(expiry).getTime() <= Date.now()) {
      setValidation("Chọn thời hạn trong tương lai hoặc chọn Không hết hạn.");
      return;
    }
    setValidation("");
    void save(capacity ? Number(capacity) : null, expiry ? new Date(expiry).toISOString() : null);
  }
  return (
    <div className="space-y-4">
      {error && (
        <p role="alert" className="bg-danger-soft text-danger rounded-md p-3">
          {error}
        </p>
      )}
      {message && (
        <p role="status" className="text-success">
          {message}
        </p>
      )}
      {!settings ? (
        !error && <p role="status">Đang tải cấu hình…</p>
      ) : (
        <>
          <p
            role="status"
            className={stopped ? "text-danger font-semibold" : "text-success font-semibold"}
          >
            {stopped ? "Đang dừng nhận học sinh" : "Đang nhận học sinh bằng mã"}
          </p>
          {stopped && (
            <p className="text-muted text-sm">
              Đổi mã không mở lại lớp. Chọn “Mở lại” để bỏ thời hạn đã hết; giới hạn sĩ số vẫn áp
              dụng.
            </p>
          )}
          <form onSubmit={submit} className="space-y-4">
            <label className="block font-semibold">
              Sĩ số tối đa
              <input
                name="capacity"
                type="number"
                min={1}
                value={capacity}
                onChange={(event) => setCapacity(event.target.value)}
                placeholder="Không giới hạn"
                className="border-line mt-2 w-full rounded-md border p-3 font-normal"
                disabled={busy}
              />
            </label>
            <label className="block font-semibold" htmlFor="join-expiry">
              Mã hết hạn lúc (giờ trên thiết bị của bạn)
              <input
                id="join-expiry"
                name="expiry"
                type="datetime-local"
                min={localDate(new Date().toISOString())}
                value={expiry}
                onChange={(event) => {
                  setExpiry(event.target.value);
                  setValidation("");
                }}
                aria-describedby={validation ? "expiry-error" : "expiry-help"}
                aria-invalid={Boolean(validation)}
                className="border-line mt-2 w-full rounded-md border p-3 font-normal"
                disabled={busy}
              />
            </label>
            <p id="expiry-help" className="text-muted text-sm">
              Để trống nếu không giới hạn thời gian. Thời hạn trong quá khứ sẽ dừng nhận học sinh.
            </p>
            <div className="flex flex-wrap gap-3" aria-label="Chọn nhanh thời hạn">
              {([1, 7] as const).map((days) => (
                <button
                  className={quickPick}
                  type="button"
                  key={days}
                  disabled={busy}
                  onClick={() => {
                    setExpiry(localDate(new Date(Date.now() + days * 86400000).toISOString()));
                    setValidation("");
                  }}
                >
                  Hết hạn sau {days} ngày
                </button>
              ))}
              <button
                type="button"
                disabled={busy}
                className={quickPick}
                onClick={() => {
                  setExpiry("");
                  setValidation("");
                }}
              >
                Không hết hạn
              </button>
            </div>
            <AnimatePresence initial={false}>
              {validation && (
                <motion.p
                  animate={{ opacity: 1, height: "auto" }}
                  className="bg-danger-soft text-danger overflow-hidden rounded-md p-3"
                  exit={{ opacity: 0, height: 0, paddingBlock: 0 }}
                  id="expiry-error"
                  initial={{ opacity: 0, height: 0, paddingBlock: 0 }}
                  role="alert"
                >
                  {validation}
                </motion.p>
              )}
            </AnimatePresence>
            <button
              className="bg-brand rounded-md px-4 py-3 font-semibold text-white enabled:hover:brightness-95 disabled:opacity-50"
              disabled={busy}
              type="submit"
            >
              Lưu điều kiện
            </button>
          </form>
          <div className="border-line flex flex-wrap gap-4 border-t pt-4">
            <button
              className="action-link text-brand"
              type="button"
              disabled={busy}
              onClick={() => setRotating(true)}
            >
              Đổi mã tham gia
            </button>
            <button
              className={`action-link ${stopped ? "text-brand" : "text-danger"}`}
              type="button"
              disabled={busy}
              onClick={() =>
                void save(settings.capacity, stopped ? null : new Date().toISOString())
              }
            >
              {stopped ? "Mở lại" : "Dừng nhận học sinh ngay"}
            </button>
          </div>
        </>
      )}
      <AnimatePresence>
        {rotating && (
          <ConfirmDialog
            title="Đổi mã tham gia?"
            description="Mã cũ sẽ ngừng hoạt động ngay. Thời hạn hiện tại vẫn được giữ, kể cả khi lớp đang dừng nhận."
            confirmLabel="Đổi mã"
            busy={busy}
            onCancel={() => setRotating(false)}
            onConfirm={() =>
              void rotate().then((success) => {
                if (success) {
                  setRotating(false);
                }
              })
            }
          />
        )}
      </AnimatePresence>
    </div>
  );
}
const quickPick =
  "border-line text-brand enabled:hover:border-brand enabled:hover:bg-brand-soft rounded-full border px-3 py-1.5 text-sm font-semibold disabled:opacity-50";
function localDate(value: string | null) {
  if (!value) return "";
  const date = new Date(value);
  return new Date(date.getTime() - date.getTimezoneOffset() * 60000).toISOString().slice(0, 16);
}
