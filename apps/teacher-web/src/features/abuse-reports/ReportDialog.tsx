import { useId, useState } from "react";
import { Button, CountedTextarea, Dialog } from "@teachmate/ui";
import { reportCategories, type ReportCategory } from "@teachmate/api-client/moderation";
import { useSubmitReport } from "./useSubmitReport";

export type ReportTarget = { id: string; name: string };

export function ReportDialog({
  token,
  targets,
  fixed,
  loading,
  loadError,
  onRetry,
  onClose,
}: {
  token: string;
  targets: ReportTarget[];
  fixed?: boolean;
  loading?: boolean;
  loadError?: string;
  onRetry?: () => void;
  onClose: () => void;
}) {
  const [target, setTarget] = useState("");
  const field = useId();
  const [category, setCategory] = useState<ReportCategory | "">("");
  const [description, setDescription] = useState("");
  const { busy, received, error, submit, clearError } = useSubmitReport(token);
  const selected = fixed ? targets[0] : targets.find((item) => item.id === target);

  const select =
    "border-line bg-paper focus-visible:ring-brand/30 mt-2 block w-full min-w-0 cursor-pointer rounded-xl border p-3 text-sm focus-visible:ring-4 disabled:opacity-60";
  return (
    <Dialog title="Báo cáo tài khoản" onClose={onClose} busy={busy}>
      {received ? (
        <div className="space-y-4">
          <p
            role="status"
            className="bg-brand-soft text-brand rounded-xl p-4 text-sm font-semibold"
          >
            Đã gửi báo cáo. Cảm ơn bạn.
          </p>
          <Button
            className="bg-brand w-full rounded-lg px-4 py-2.5 font-semibold text-white enabled:hover:brightness-95"
            onClick={onClose}
          >
            Xong
          </Button>
        </div>
      ) : loading ? (
        <p role="status" className="text-muted text-sm">
          Đang tải tài khoản…
        </p>
      ) : loadError ? (
        <div className="space-y-3">
          <p role="alert" className="text-danger text-sm">
            {loadError}
          </p>
          <Button
            onClick={onRetry}
            className="border-line hover:bg-app w-full rounded-lg border px-4 py-2"
          >
            Thử lại
          </Button>
        </div>
      ) : targets.length === 0 ? (
        <p className="text-muted text-sm">Chưa có tài khoản liên kết để báo cáo.</p>
      ) : (
        <form
          className="space-y-4"
          onSubmit={(event) => {
            event.preventDefault();
            if (selected && category) void submit(selected.id, category, description);
          }}
        >
          {fixed ? (
            <p className="bg-app wrap-anywhere rounded-xl p-3 text-sm">
              <span className="text-muted block text-xs">Tài khoản</span>
              <strong>{selected?.name}</strong>
            </p>
          ) : (
            <div>
              <label htmlFor={`${field}-target`} className="block text-sm font-semibold">
                Chọn tài khoản
              </label>
              <select
                id={`${field}-target`}
                className={select}
                value={target}
                required
                disabled={busy}
                onChange={(event) => {
                  setTarget(event.target.value);
                  clearError();
                }}
              >
                <option value="">Chọn tài khoản đã liên kết</option>
                {targets.map((item) => (
                  <option key={item.id} value={item.id}>
                    {item.name}
                  </option>
                ))}
              </select>
            </div>
          )}
          <div>
            <label htmlFor={`${field}-category`} className="block text-sm font-semibold">
              Lý do
            </label>
            <select
              id={`${field}-category`}
              className={select}
              value={category}
              required
              disabled={busy}
              onChange={(event) => {
                setCategory(event.target.value as ReportCategory | "");
                clearError();
              }}
            >
              <option value="">Chọn lý do báo cáo</option>
              {(Object.keys(reportCategories) as ReportCategory[]).map((value) => (
                <option key={value} value={value}>
                  {reportCategories[value]}
                </option>
              ))}
            </select>
          </div>
          <CountedTextarea
            label="Mô tả (không bắt buộc)"
            value={description}
            limit={1000}
            onChange={setDescription}
            disabled={busy}
          />
          {error && (
            <p role="alert" className="bg-danger-soft text-danger rounded-xl p-3 text-sm">
              {error}
            </p>
          )}
          <Button
            type="submit"
            disabled={busy}
            className="bg-brand focus-visible:ring-brand/30 w-full rounded-xl px-4 py-2.5 font-semibold text-white focus-visible:ring-4 enabled:hover:brightness-95 disabled:opacity-60"
          >
            {busy ? "Đang gửi…" : "Gửi báo cáo"}
          </Button>
        </form>
      )}
    </Dialog>
  );
}
